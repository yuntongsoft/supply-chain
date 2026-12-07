package com.supplychain.common.ai;

import com.supplychain.common.util.DistributedLock;
import com.supplychain.module.system.entity.AiTaskLog;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 草稿串联（上游单据确认 → 下游草稿）：业务事务内只落一行 status=0 的 outbox，
 * 调用放到 afterCommit 的 aiTaskExecutor 里，进程中断由 {@link #retryStale()} 兜底补跑。
 * <p>
 * 关闸时不插新行、执行前重读闸，是为了让「关闭开关后系统行为与今天完全一致」可被验证；
 * 未登记的环节一律不投递，禁止为未知环节发起一次模型调用。
 * <p>
 * 除了串联，这里还代管批量生成器（如补货建议）需要的 outbox 原语：{@link #enabled}、{@link #createOutbox}、
 * {@link #skipOutbox}。业务模块一律经本类读闸与落 ai_task_log，不直接持 {@link AiSwitchGuard} 或 {@link AiTaskLedger}，
 * 否则「唯一写入点」和「唯一开闸判定」两处红线都要另找拦点。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Slf4j
@Component
public class AiDraftPipeline {

    /** 创建不足这个分钟数的待执行行还在首次投递里，兜底任务不抢 */
    private static final int STALE_MINUTES = 5;

    private final AiSwitchGuard switchGuard;
    private final AiTaskLedger ledger;
    private final AiTaskDispatcher dispatcher;
    private final AiGateway gateway;
    private final DistributedLock distributedLock;
    private final Map<String, AiDraftJob> jobs;

    public AiDraftPipeline(AiSwitchGuard switchGuard, AiTaskLedger ledger, AiTaskDispatcher dispatcher,
                           AiGateway gateway, DistributedLock distributedLock, ObjectProvider<AiDraftJob> jobProvider) {
        this.switchGuard = switchGuard;
        this.ledger = ledger;
        this.dispatcher = dispatcher;
        this.gateway = gateway;
        this.distributedLock = distributedLock;
        this.jobs = new LinkedHashMap<>();
        List<AiDraftJob> registered = jobProvider.orderedStream().toList();
        for (AiDraftJob job : registered) {
            this.jobs.putIfAbsent(job.task().getCode(), job);
        }
    }

    /**
     * 上游单据确认时调用。任何不满足条件的情况都静默返回 null：串联失败不能让审核多一个前置条件。
     *
     * @return 待执行行 ID，未投递时为 null
     */
    public Long enqueue(AiTaskType task, AiEnd end, String bizType, Long bizId, Long storeId, Long supplierId) {
        if (task == null || !jobs.containsKey(task.getCode())) {
            log.debug("[AI串联] 环节 {} 没有登记的草稿实现，不投递", task == null ? "null" : task.getCode());
            return null;
        }
        AiSwitchGuard.State gate = switchGuard.gate(task);
        if (!gate.enabled()) {
            return null;
        }
        if (ledger.findPending(task.getCode(), bizType, bizId) != null) {
            return null;
        }
        AiTaskLog row = new AiTaskLog();
        row.setTaskType(task.getCode());
        row.setBizType(bizType);
        row.setBizId(bizId);
        row.setStoreId(storeId);
        row.setSupplierId(supplierId);
        row.setEndCode(end == null ? AiEnd.ADMIN.getCode() : end.getCode());
        row.setNeedLevel(task.getDataLevel());
        row.setTriggerType(AiTrigger.CHAINED.code());
        row.setStatus(AiTaskLedger.STATUS_PENDING);
        Long logId = ledger.insertPending(row);
        if (logId != null) {
            dispatcher.dispatchAfterCommit(() -> execute(logId));
        }
        return logId;
    }

    /**
     * 环节当前是否可调用模型，与 {@link #enqueue} 内的判定同源：批量生成器用它决定要不要建 outbox 行，
     * 不能自己持 AiSwitchGuard，否则关闸语义会在「业务读到闸」和「网关重读闸」两处各写一遍。
     */
    public boolean enabled(AiTaskType task) {
        return task != null && switchGuard.gate(task).enabled();
    }

    /**
     * 批量生成器的 outbox 行：跟随调用方事务插一行 status=0，返回行 ID 供业务回写自身表的 ai_task_id。
     * 与 {@link #enqueue} 的串联行不同，这里不自动投递——一批建议按门店切分后各有请求体，
     * 由业务在事务提交后自行把每批投进 aiTaskExecutor；写库失败返回 null，调用侧据此跳过而不影响业务。
     */
    public Long createOutbox(AiTaskType task, AiEnd end, String bizType, Long bizId, Long storeId, Integer triggerType) {
        AiTaskLog row = new AiTaskLog();
        row.setTaskType(task.getCode());
        row.setBizType(bizType);
        row.setBizId(bizId);
        row.setStoreId(storeId);
        row.setEndCode(end == null ? AiEnd.ADMIN.getCode() : end.getCode());
        row.setNeedLevel(task.getDataLevel());
        row.setTriggerType(triggerType == null ? 0 : triggerType);
        row.setStatus(AiTaskLedger.STATUS_PENDING);
        return ledger.insertPending(row);
    }

    /**
     * outbox 行没投出去（队列满）时置为跳过并留可复现的原因，不静默留在 status=0 冒充待执行。
     */
    public void skipOutbox(Long logId, AiErrorCode code, String detail) {
        ledger.skip(logId, code, detail);
    }

    /**
     * 执行一条串联行。首次投递与兜底补跑共用同一条路径，重读开关与业务态都在这里面。
     */
    public void execute(Long logId) {
        AiTaskLog head = ledger.find(logId);
        if (head == null) {
            return;
        }
        if (head.getStatus() != null && head.getStatus() != AiTaskLedger.STATUS_PENDING) {
            return;
        }
        AiTaskType task = AiTaskType.of(head.getTaskType());
        if (task == null) {
            ledger.skip(logId, AiErrorCode.MISSING_INPUT, "环节 " + head.getTaskType() + " 不在注册表里，无法重建请求");
            return;
        }
        AiSwitchGuard.State gate = switchGuard.gate(task);
        if (!gate.enabled()) {
            ledger.skip(logId, AiErrorCode.AI_DISABLED, gate.message());
            return;
        }
        AiDraftJob job = jobs.get(task.getCode());
        if (job == null) {
            ledger.skip(logId, AiErrorCode.MISSING_INPUT, "环节 " + task.getCode() + " 没有登记的草稿实现");
            return;
        }
        AiCallRequest request;
        try {
            request = job.request(head);
        } catch (Exception e) {
            log.warn("[AI串联] 重建请求失败: id={}, task={}, err={}", logId, task.getCode(), e.toString());
            ledger.skip(logId, AiErrorCode.MISSING_INPUT, "上游单据数据不完整，未能重建请求");
            return;
        }
        if (request == null) {
            ledger.skip(logId, AiErrorCode.INVALIDATED, "上游单据已关闭或撤回，本次不生成下游草稿");
            return;
        }
        request.setPendingLogId(logId);
        request.setTriggerType(AiTrigger.CHAINED.code());
        gateway.call(request);
    }

    /**
     * 兜底补跑：提交后进程立刻重启、或投递时队列满，都会留下 status=0 的行。
     * 锁保证多实例只跑一次；每行都按上面的判定重走一遍，跳过时写清原因。
     * <p>
     * 这里只投递不执行：定时任务是单线程调度器，与过期询价、逾期检查同池，
     * 一轮最多 50 行、每行 5~30 秒，留在调度线程里会把其他定时任务一起拖住。
     * 队列满时行仍是 status=0，交给下一轮，不在这里改状态。
     */
    @Scheduled(cron = "0 5/10 * * * ?")
    public void retryStale() {
        distributedLock.tryExecuteWithLock("retryStaleAiDraft", () -> {
            for (AiTaskLog head : ledger.findStalePending(STALE_MINUTES)) {
                Long logId = head.getId();
                dispatcher.submit(() -> execute(logId));
            }
        });
    }
}
