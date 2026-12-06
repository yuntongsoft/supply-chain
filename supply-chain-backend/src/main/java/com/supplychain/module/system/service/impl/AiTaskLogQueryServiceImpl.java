package com.supplychain.module.system.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.ai.AiTaskLedger;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.system.dto.AiTaskLogDTO;
import com.supplychain.module.system.dto.AiTaskStatusCountDTO;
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

    @Override
    public PageResult<AiTaskLogDTO> page(PageParam param, AiTaskLogQueryVO query) {
        Page<AiTaskLogDTO> page = new Page<>(param.getPageNum(), param.getPageSize());
        List<AiTaskLogDTO> records = aiTaskLogMapper.selectLogPage(page, query);
        records.forEach(this::fillTaskLabel);
        return PageResult.of(records, page.getTotal(), param.getPageNum(), param.getPageSize());
    }

    @Override
    public AiTaskStatusCountDTO statusCount(AiTaskLogQueryVO query) {
        AiTaskStatusCountDTO counts = AiTaskStatusCountDTO.builder()
                .pending(0).generated(0).adopted(0).ignored(0).failed(0).build();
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
     * 环节中文名只从 AiTaskType 取：前端硬编码一份，枚举改文案时页面就成了第二份真相。
     * 环节下线后历史行的 code 读不到枚举，回落成 code 本身而不是留空。
     */
    private void fillTaskLabel(AiTaskLogDTO dto) {
        AiTaskType type = AiTaskType.of(dto.getTaskType());
        dto.setTaskLabel(type == null ? dto.getTaskType() : type.getLabel());
    }
}
