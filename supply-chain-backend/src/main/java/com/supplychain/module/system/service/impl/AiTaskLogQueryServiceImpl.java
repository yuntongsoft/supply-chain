package com.supplychain.module.system.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.ai.AiEnd;
import com.supplychain.common.ai.AiSwitchGuard;
import com.supplychain.common.ai.AiTaskLedger;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.system.dto.AiDraftDTO;
import com.supplychain.module.system.dto.AiTaskLogDTO;
import com.supplychain.module.system.dto.AiTaskStatusCountDTO;
import com.supplychain.module.system.entity.AiTaskLog;
import com.supplychain.module.system.mapper.AiTaskLogMapper;
import com.supplychain.module.system.service.AiTaskLogQueryService;
import com.supplychain.module.system.vo.AiTaskLogQueryVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * AI 调用记录查询实现
 *
 * @author supply-chain
 * @since 2026-12-06
 */
@Service
@RequiredArgsConstructor
public class AiTaskLogQueryServiceImpl implements AiTaskLogQueryService {

    private final AiTaskLogMapper aiTaskLogMapper;
    /** 回查草稿走记账器的读方法：表未迁移或行被清理时它自己吞异常返回空，业务页按「没有草稿」处理 */
    private final AiTaskLedger aiTaskLedger;
    /** 草稿回查与模型调用共用同一个闸：关闸后已存的 AI 值只在出参里屏蔽，不动库里的字节 */
    private final AiSwitchGuard aiSwitchGuard;

    @Override
    public PageResult<AiTaskLogDTO> page(PageParam param, AiTaskLogQueryVO query) {
        applyWindow(query);
        Page<AiTaskLogDTO> page = new Page<>(param.getPageNum(), param.getPageSize());
        List<AiTaskLogDTO> records = aiTaskLogMapper.selectLogPage(page, query);
        records.forEach(this::fillTaskLabel);
        return PageResult.of(records, page.getTotal(), param.getPageNum(), param.getPageSize());
    }

    @Override
    public AiTaskStatusCountDTO statusCount(AiTaskLogQueryVO query) {
        String windowNote = applyWindow(query);
        AiTaskStatusCountDTO counts = AiTaskStatusCountDTO.builder()
                .pending(0).generated(0).adopted(0).ignored(0).failed(0)
                .windowNote(windowNote).build();
        long total = 0L;
        for (Map<String, Object> row : aiTaskLogMapper.countByStatus(query)) {
            int status = ((Number) row.get("status")).intValue();
            int value = ((Number) row.get("total")).intValue();
            switch (status) {
                case AiTaskLedger.STATUS_PENDING -> counts.setPending(value);
                case AiTaskLedger.STATUS_GENERATED -> counts.setGenerated(value);
                case AiTaskLedger.STATUS_ADOPTED -> counts.setAdopted(value);
                case AiTaskLedger.STATUS_IGNORED -> counts.setIgnored(value);
                case AiTaskLedger.STATUS_FAILED -> counts.setFailed(value);
            }
            // total 取全部分组之和而不是五个桶之和：状态由 AiTaskLedger 写入，
            // 一旦出现未预期的值，宁可「全部」比五个桶多出这一行，也不要把它从计数里抹掉
            total += value;
        }
        counts.setTotal(total);
        return counts;
    }

    /**
     * 时间窗规则收在 {@link AiAuditWindow}，与采纳效果页共用；这里只把它落回查询对象，
     * 并带出兜底与收敛的说明句，让页面说清看到的是哪一段。
     *
     * @return 兜底说明；用户所选区间原样生效时返回 null
     */
    private static String applyWindow(AiTaskLogQueryVO query) {
        AiAuditWindow.Resolved window = AiAuditWindow.resolve(query.getStartTime(), query.getEndTime());
        query.setStartTime(window.start());
        query.setEndTime(window.end());
        return window.note();
    }

    /**
     * 环节中文名只从 AiTaskType 取：前端硬编码一份，枚举改文案时页面就成了第二份真相。
     * 环节下线后历史行的 code 读不到枚举，回落成 code 本身而不是留空。
     */
    private void fillTaskLabel(AiTaskLogDTO dto) {
        AiTaskType type = AiTaskType.of(dto.getTaskType());
        dto.setTaskLabel(type == null ? dto.getTaskType() : type.getLabel());
    }

    @Override
    public AiDraftDTO latestDraft(AiTaskType task, String bizType, Long bizId, AiEnd end) {
        if (task == null || bizId == null) {
            return null;
        }
        // 关闸时草稿只在出参里屏蔽，库里的字节不动：读草稿的入口收在这里，
        // 各环节就不用各写一遍「AI 是否开着」的判定，也不会出现某一环漏判
        if (!aiSwitchGuard.gate(task).enabled()) {
            return null;
        }
        AiTaskLog row = aiTaskLedger.find(aiTaskLedger.findGenerated(
                task.getCode(), bizType, bizId, end == null ? null : end.getCode()));
        if (row == null) {
            return null;
        }
        return AiDraftDTO.builder()
                .logId(row.getId())
                .draftValues(row.getDraftValues())
                .rationale(row.getRationale())
                .confidence(row.getConfidence())
                .model(row.getModel())
                .generatedTime(row.getCreateTime())
                .build();
    }
}
