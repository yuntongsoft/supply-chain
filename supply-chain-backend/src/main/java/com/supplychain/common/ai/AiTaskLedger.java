package com.supplychain.common.ai;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.supplychain.module.system.entity.AiTaskLog;
import com.supplychain.module.system.mapper.AiTaskLogMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;

/**
 * ai_task_log 的唯一写入点。
 * 记账走 REQUIRES_NEW 独立事务并吞异常：业务回滚不能带走拦截记录，记账失败也不能带崩业务。
 * 例外是串联行（{@link #insertPending}）——它要与业务事务一起提交，充当轻量 outbox。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiTaskLedger {

    /** 待执行/生成中 */
    public static final int STATUS_PENDING = 0;
    /** 已生成 */
    public static final int STATUS_GENERATED = 1;
    /** 已采纳 */
    public static final int STATUS_ADOPTED = 2;
    /** 已忽略 */
    public static final int STATUS_IGNORED = 3;
    /** 失败或被跳过 */
    public static final int STATUS_FAILED = 4;

    /** error_detail 列宽，结论句在生成处就按它截断，避免 1406 把整行拦掉 */
    public static final int ERROR_DETAIL_MAX = 1000;
    private static final int BLOCKED_FIELDS_MAX = 500;

    private final AiTaskLogMapper aiTaskLogMapper;

    /**
     * 串联行插入：跟随调用方的业务事务，不加 REQUIRES_NEW，
     * 否则进程在业务提交前崩溃会留下一条指向不存在单据的任务。
     *
     * @return 行 ID，表缺失或写入失败返回 null，调用侧据此跳过投递而不影响业务
     */
    public Long insertPending(AiTaskLog row) {
        try {
            applyDefaults(row);
            aiTaskLogMapper.insert(row);
            return row.getId();
        } catch (Exception e) {
            log.warn("[AI记账] 串联行写入失败，跳过本次投递: task={}, err={}", row.getTaskType(), e.getMessage());
            return null;
        }
    }

    /**
     * 一次性落库（手动点击路径），失败返回 null 不影响业务
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public Long record(AiTaskLog row) {
        try {
            applyDefaults(row);
            aiTaskLogMapper.insert(row);
            return row.getId();
        } catch (Exception e) {
            // 超长被 STRICT_TRANS_TABLES 拒绝时这一行永远记不上，必须单独留痕
            log.warn("[AI记账] 写入失败: task={}, err={}", row.getTaskType(), e.toString());
            return null;
        }
    }

    /**
     * 更新已有行（串联执行、重新生成）。patch 里为 null 的 rationale/draft_values 会被写空，
     * 这正是「本次生成被拦截就不该留着上一轮结论」的语义。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public boolean update(Long id, AiTaskLog patch) {
        if (id == null) {
            return false;
        }
        try {
            patch.setId(id);
            patch.setBlockedFields(truncate(patch.getBlockedFields(), BLOCKED_FIELDS_MAX));
            patch.setErrorDetail(truncate(patch.getErrorDetail(), ERROR_DETAIL_MAX));
            aiTaskLogMapper.updateById(patch);
            return true;
        } catch (Exception e) {
            log.warn("[AI记账] 更新失败: id={}, err={}", id, e.toString());
            return false;
        }
    }

    /**
     * 采纳回写：按主键条件更新 status 1→2，重复回写影响行数 0，不覆盖首次采纳人
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public int adopt(Long id, Long adoptedBy) {
        return transit(id, STATUS_GENERATED, STATUS_ADOPTED, adoptedBy, null, false);
    }

    /**
     * 人工忽略：status 1→3
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public int ignore(Long id, Long operatorId) {
        return transit(id, STATUS_GENERATED, STATUS_IGNORED, operatorId, null, false);
    }

    /**
     * 失效回退：取消中标、询价关闭、要货撤回、报价撤回把 2→1 并记一句原因，
     * 不设「已失效」状态，这一行要重新回到待处置而不是被统计吃掉
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public int revert(Long id, String reason) {
        return transit(id, STATUS_ADOPTED, STATUS_GENERATED, null, reason, true);
    }

    /**
     * 串联行被跳过（关闸 / 本环节关了 LLM / 上游单据已关闭）：0→4 并写清原因
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public int skip(Long id, AiErrorCode code, String detail) {
        try {
            AiTaskLog patch = new AiTaskLog();
            patch.setStatus(STATUS_FAILED);
            patch.setErrorMsg(code.name());
            patch.setErrorDetail(truncate(detail, ERROR_DETAIL_MAX));
            patch.setDurationMs(0L);
            LambdaUpdateWrapper<AiTaskLog> wrapper = new LambdaUpdateWrapper<AiTaskLog>()
                    .eq(AiTaskLog::getId, id)
                    .eq(AiTaskLog::getStatus, STATUS_PENDING);
            return aiTaskLogMapper.update(patch, wrapper) > 0 ? 1 : 0;
        } catch (Exception e) {
            log.warn("[AI记账] 跳过处置失败: id={}, err={}", id, e.toString());
            return 0;
        }
    }

    /**
     * 找同一业务对象上未采纳的生成行，重新生成时替换它而不是再插一条
     *
     * @return 行 ID，没有则 null
     */
    public Long findGenerated(String taskType, String bizType, Long bizId) {
        try {
            AiTaskLog row = aiTaskLogMapper.selectOne(new LambdaQueryWrapper<AiTaskLog>()
                    .select(AiTaskLog::getId)
                    .eq(AiTaskLog::getTaskType, taskType)
                    .eq(bizType != null, AiTaskLog::getBizType, bizType)
                    .eq(bizId != null, AiTaskLog::getBizId, bizId)
                    .eq(AiTaskLog::getStatus, STATUS_GENERATED)
                    .orderByDesc(AiTaskLog::getId)
                    .last("LIMIT 1"));
            return row == null ? null : row.getId();
        } catch (Exception e) {
            log.warn("[AI记账] 查重失败，按新行处理: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 输入摘要，仅供重复点击去重使用，不参与任何跨表关联
     */
    public String digest(String input) {
        if (input == null) {
            return null;
        }
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash).substring(0, 32);
        } catch (Exception e) {
            return null;
        }
    }

    private int transit(Long id, int from, int to, Long operatorId, String reason, boolean clearAdoption) {
        if (id == null) {
            return 0;
        }
        try {
            AiTaskLog patch = new AiTaskLog();
            patch.setStatus(to);
            if (clearAdoption) {
                // 退回待采纳时要清掉采纳痕迹，否则审计上仍显示「某人已采纳」；
                // error_msg 只能是枚举名，给人看的那句失效原因进 error_detail
                patch.setErrorMsg(AiErrorCode.INVALIDATED.name());
                patch.setErrorDetail(truncate(reason, ERROR_DETAIL_MAX));
            } else if (operatorId != null) {
                patch.setAdoptedBy(operatorId);
                patch.setAdoptedTime(LocalDateTime.now());
            }
            LambdaUpdateWrapper<AiTaskLog> wrapper = new LambdaUpdateWrapper<AiTaskLog>()
                    .eq(AiTaskLog::getId, id)
                    .eq(AiTaskLog::getStatus, from);
            if (clearAdoption) {
                wrapper.set(AiTaskLog::getAdoptedBy, null).set(AiTaskLog::getAdoptedTime, null);
            }
            return aiTaskLogMapper.update(patch, wrapper);
        } catch (Exception e) {
            log.warn("[AI记账] 状态回写失败: id={}, {}→{}, err={}", id, from, to, e.toString());
            return 0;
        }
    }

    private void applyDefaults(AiTaskLog row) {
        if (row.getStatus() == null) {
            row.setStatus(STATUS_PENDING);
        }
        if (row.getSanitizerVersion() == null) {
            row.setSanitizerVersion(AiPatterns.VERSION);
        }
        if (row.getPromptVersion() == null) {
            row.setPromptVersion(AiPromptCatalog.VERSION);
        }
        if (row.getTriggerType() == null) {
            row.setTriggerType(0);
        }
        row.setBlockedFields(truncate(row.getBlockedFields(), BLOCKED_FIELDS_MAX));
        row.setErrorDetail(truncate(row.getErrorDetail(), ERROR_DETAIL_MAX));
    }

    private String truncate(String value, int max) {
        if (value == null || value.length() <= max) {
            return value;
        }
        return value.substring(0, max - 1) + "…";
    }
}
