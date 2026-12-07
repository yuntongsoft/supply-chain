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
import java.util.List;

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
     * 更新已有行（串联执行、重新生成）。本轮没有结论时上一轮的 draft_values/rationale 要被写空，
     * 否则前端会把旧草稿当成本轮结果交付。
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
            // 抹空只能挂在这一条路径上，不能靠列上的 ALWAYS 策略：那会让采纳、跳过这些
            // 只改状态的 UPDATE 一起抹掉上一轮，§7 修改率就没有比对依据了
            LambdaUpdateWrapper<AiTaskLog> wrapper = new LambdaUpdateWrapper<AiTaskLog>()
                    .eq(AiTaskLog::getId, id);
            if (patch.getDraftValues() == null) {
                wrapper.set(AiTaskLog::getDraftValues, null);
            }
            if (patch.getRationale() == null) {
                wrapper.set(AiTaskLog::getRationale, null);
            }
            aiTaskLogMapper.update(patch, wrapper);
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
     * @param endCode 发起端码，null 表示不限；两端各起草同一业务对象时必须带上，否则各端会互相顶掉对方的行
     * @return 行 ID，没有则 null
     */
    public Long findGenerated(String taskType, String bizType, Long bizId, String endCode) {
        try {
            AiTaskLog row = aiTaskLogMapper.selectOne(new LambdaQueryWrapper<AiTaskLog>()
                    .select(AiTaskLog::getId)
                    .eq(AiTaskLog::getTaskType, taskType)
                    .eq(bizType != null, AiTaskLog::getBizType, bizType)
                    .eq(bizId != null, AiTaskLog::getBizId, bizId)
                    .eq(endCode != null, AiTaskLog::getEndCode, endCode)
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
     * 回写与失效前的读取：读不到（行被清理、表未迁移）就返回 null，由调用侧跳过，不影响业务动作
     */
    public AiTaskLog find(Long id) {
        if (id == null) {
            return null;
        }
        try {
            return aiTaskLogMapper.selectById(id);
        } catch (Exception e) {
            log.warn("[AI记账] 读取失败: id={}, err={}", id, e.toString());
            return null;
        }
    }

    /**
     * 上游单据被撤回时把命中的已采纳行退回待采纳（不设「已失效」态，否则这一行会被统计吃掉）。
     * 逐行走条件更新而不是一条批量 UPDATE，为的是每行都保留「只动 status=2」的守卫和同一句失效原因。
     *
     * @param taskType   只退这一个环节，null 表示该单据上所有环节
     * @param supplierId 只退这一家供应商的草稿，null 表示不按供应商过滤
     * @return 退回行数
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public int invalidateByBiz(String bizType, Long bizId, String taskType, Long supplierId, String reason) {
        if (bizType == null || bizId == null) {
            return 0;
        }
        try {
            List<AiTaskLog> rows = aiTaskLogMapper.selectList(new LambdaQueryWrapper<AiTaskLog>()
                    .select(AiTaskLog::getId)
                    .eq(AiTaskLog::getBizType, bizType)
                    .eq(AiTaskLog::getBizId, bizId)
                    .eq(taskType != null, AiTaskLog::getTaskType, taskType)
                    .eq(supplierId != null, AiTaskLog::getSupplierId, supplierId)
                    .eq(AiTaskLog::getStatus, STATUS_ADOPTED));
            int reverted = 0;
            for (AiTaskLog row : rows) {
                reverted += transit(row.getId(), STATUS_ADOPTED, STATUS_GENERATED, null, reason, true) > 0 ? 1 : 0;
            }
            return reverted;
        } catch (Exception e) {
            log.warn("[AI记账] 失效回退失败: biz={}#{}, err={}", bizType, bizId, e.toString());
            return 0;
        }
    }

    /**
     * 只退回一条批量任务行：补货建议一天一批，批里还有别的行被采纳时整批不能退回，
     * 由调用方判断「该批已无采纳行」后再调这里。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public int revertAdopted(Long id, String reason) {
        return transit(id, STATUS_ADOPTED, STATUS_GENERATED, null, reason, true);
    }

    /**
     * 串联投递去重：同一业务对象只允许一条待执行行，否则兜底任务会把同一下游草稿生成两遍
     */
    public Long findPending(String taskType, String bizType, Long bizId) {
        try {
            AiTaskLog row = aiTaskLogMapper.selectOne(new LambdaQueryWrapper<AiTaskLog>()
                    .select(AiTaskLog::getId)
                    .eq(AiTaskLog::getTaskType, taskType)
                    .eq(bizType != null, AiTaskLog::getBizType, bizType)
                    .eq(bizId != null, AiTaskLog::getBizId, bizId)
                    .eq(AiTaskLog::getStatus, STATUS_PENDING)
                    .orderByDesc(AiTaskLog::getId)
                    .last("LIMIT 1"));
            return row == null ? null : row.getId();
        } catch (Exception e) {
            log.warn("[AI记账] 待执行行查重失败，按无重复处理: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 兜底扫描：只捞串联行的 status=0，点击与定时路径不落待执行行
     *
     * @param beforeMinutes 创建时间早于此刻钟才算滞留，避免抢正在执行的那一行
     */
    public List<AiTaskLog> findStalePending(int beforeMinutes) {
        try {
            return aiTaskLogMapper.selectList(new LambdaQueryWrapper<AiTaskLog>()
                    .select(AiTaskLog::getId, AiTaskLog::getTaskType)
                    .eq(AiTaskLog::getStatus, STATUS_PENDING)
                    .eq(AiTaskLog::getTriggerType, AiTrigger.CHAINED.code())
                    .lt(AiTaskLog::getCreateTime, LocalDateTime.now().minusMinutes(Math.max(1, beforeMinutes)))
                    .orderByAsc(AiTaskLog::getId)
                    .last("LIMIT 50"));
        } catch (Exception e) {
            log.warn("[AI记账] 滞留串联行扫描失败，本轮跳过: {}", e.toString());
            return List.of();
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
