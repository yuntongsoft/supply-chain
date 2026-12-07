package com.supplychain.common.ai;

import com.supplychain.module.system.entity.AiTaskLog;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 采纳回写与失效回退的唯一入口。业务 Service 在提交/撤回动作之后调这里，
 * 一切回写都发生在业务事务提交之后且吞异常——AI-0-15 要求「不带该字段时行为与今天完全一致」，
 * 也要求回写失败不能把已经落库的业务动作一起带回去。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiAdoptionSupport {

    private final AiTaskLedger ledger;
    private final AiTaskDispatcher dispatcher;

    /**
     * 人工按草稿提交成功后标记已采纳。
     *
     * @param task     环节，null 表示这次没有草稿要标
     * @param aiTaskId 前端带回来的草稿行 ID，为空表示这次不是从草稿提交的
     */
    public void adopt(AiTaskType task, String bizType, Long bizId, Long aiTaskId, Long operatorId) {
        adopt(task == null ? Set.<AiTaskType>of() : Set.of(task), bizType, bizId, aiTaskId, operatorId);
    }

    /**
     * 同一件事可能留下两种草稿行时按集合放行：报价识别的视觉与 PDF 通道记 `quote_ocr`，
     * 表格靠模型认表头时记 `quote_sheet_mapping`，两者都是「这次提交用的那份草稿」。
     * 只认其中一个码的话，另一个会在日志里长期报「任务不一致」，看不出是真伪造还是登记漏了。
     * 这里的空集合是「没有可回写的环节」而直接跳过，与 {@link #invalidate(Collection, String, Long, Long, String)}
     * 的「空即全部」相反：退采纳能按单据整体退，标已采纳必须落到一个具体码上。
     */
    public void adopt(Collection<AiTaskType> tasks, String bizType, Long bizId, Long aiTaskId, Long operatorId) {
        if (aiTaskId == null || tasks == null || tasks.isEmpty()) {
            return;
        }
        Set<String> allowed = tasks.stream().map(AiTaskType::getCode).collect(Collectors.toUnmodifiableSet());
        dispatcher.runAfterCommit(() -> doAdopt(allowed, bizType, bizId, aiTaskId, operatorId));
    }

    /**
     * 整张单据关闭：这张单上所有环节的已采纳行退回待采纳，否则采纳率分子里会留着已经被撤销的定标
     */
    public void invalidate(String bizType, Long bizId, String reason) {
        invalidate(Set.<AiTaskType>of(), bizType, bizId, null, reason);
    }

    /**
     * 只退一条链路：取消中标不该动供应商自己的识别草稿，供应商撤回报价也不该动总部的评标结论——
     * 撤回方按状态机必然不是中标方，人工那次定标仍然是既成事实。
     *
     * @param task       环节，null 表示该单据上所有环节
     * @param supplierId 只退这一家供应商的草稿，null 表示不按供应商过滤
     */
    public void invalidate(AiTaskType task, String bizType, Long bizId, Long supplierId, String reason) {
        invalidate(task == null ? Set.<AiTaskType>of() : Set.of(task), bizType, bizId, supplierId, reason);
    }

    /**
     * 按环节集合退回，与 {@link #adopt(Collection, String, Long, Long, Long)} 成对：
     * 采纳时认两个码，撤回时就退两个码，否则映射那条会停在已采纳，成为采纳率分子里的既成事实。
     *
     * @param tasks 环节集合，null 或空表示该单据上所有环节
     */
    public void invalidate(Collection<AiTaskType> tasks, String bizType, Long bizId, Long supplierId, String reason) {
        dispatcher.runAfterCommit(() -> {
            int reverted = 0;
            if (tasks == null || tasks.isEmpty()) {
                reverted += ledger.invalidateByBiz(bizType, bizId, null, supplierId, reason);
            } else {
                for (AiTaskType task : tasks) {
                    reverted += ledger.invalidateByBiz(bizType, bizId, task.getCode(), supplierId, reason);
                }
            }
            if (reverted > 0) {
                log.info("[AI采纳] {}#{} 的已采纳行退回 {} 条：{}", bizType, bizId, reverted, reason);
            }
        });
    }

    /**
     * 只退一条批量日志：批量草稿一行日志代表一批建议，批里仍有别的行被采纳时整批退回会把
     * 「至少一行被采纳」抹成未采纳，所以只在最后一条采纳被撤回时由调用方调这里。
     */
    public void invalidateBatch(AiTaskType task, String bizType, Long bizId, Long aiTaskId, String reason) {
        if (aiTaskId == null) {
            return;
        }
        dispatcher.runAfterCommit(() -> {
            AiTaskLog row = ledger.find(aiTaskId);
            if (row == null || !Objects.equals(task.getCode(), row.getTaskType())
                    || !Objects.equals(bizType, row.getBizType())
                    || !Objects.equals(bizId, row.getBizId())) {
                log.warn("[AI失效] 批量日志回退被拒绝，任务与本次业务对象不一致: id={}, expect={}#{}",
                        aiTaskId, bizType, bizId);
                return;
            }
            if (ledger.revertAdopted(aiTaskId, reason) > 0) {
                log.info("[AI失效] 批量日志 {} 退回待采纳：{}", aiTaskId, reason);
            }
        });
    }

    /**
     * 人工忽略这条建议（「不再提示本次建议」）：与采纳同样先核对任务归属，
     * 伪造别单的 aiTaskId 不能把别人的草稿置成已忽略。
     * 同步执行而不套 afterCommit——这个接口本身不在业务事务里，页面要点到即生效才知道有没有写成。
     *
     * @return 是否真的改动了那一行（已采纳或已忽略的行返回 false）
     */
    public boolean ignore(AiTaskType task, String bizType, Long bizId, Long aiTaskId, Long operatorId) {
        AiTaskLog row = ledger.find(aiTaskId);
        if (row == null || !Objects.equals(task.getCode(), row.getTaskType())
                || !Objects.equals(bizType, row.getBizType())
                || !Objects.equals(bizId, row.getBizId())) {
            log.warn("[AI忽略] 处置被拒绝，任务与本次业务对象不一致: id={}, expect={}#{}",
                    aiTaskId, bizType, bizId);
            return false;
        }
        return ledger.ignore(aiTaskId, operatorId) > 0;
    }

    private void doAdopt(Set<String> allowedTasks, String bizType, Long bizId, Long aiTaskId, Long operatorId) {
        AiTaskLog row = ledger.find(aiTaskId);
        // 伪造他人或别单的 ID 时不回写、不报错、不影响提交：这一行不属于本次提交对象
        if (row == null || !allowedTasks.contains(row.getTaskType())
                || !Objects.equals(bizType, row.getBizType())
                || !Objects.equals(bizId, row.getBizId())) {
            log.warn("[AI采纳] 回写被忽略，任务与本次提交对象不一致: id={}, expect={}#{}",
                    aiTaskId, bizType, bizId);
            return;
        }
        if (ledger.adopt(aiTaskId, operatorId) == 0) {
            log.info("[AI采纳] 未命中待采纳行（重复提交或已被处置）: id={}", aiTaskId);
        }
    }
}
