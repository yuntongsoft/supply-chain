package com.supplychain.module.system.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.system.dto.AiTaskLogDTO;
import com.supplychain.module.system.dto.AiTaskStatusCountDTO;
import com.supplychain.module.system.vo.AiTaskLogQueryVO;

/**
 * AI 调用记录只读查询，不影响 ai_task_log 的写入链
 *
 * @author supply-chain
 * @since 2026-12-06
 */
public interface AiTaskLogQueryService {

    /**
     * 分页列出调用记录，环节名取自 AiTaskType
     */
    PageResult<AiTaskLogDTO> page(PageParam param, AiTaskLogQueryVO query);

    /**
     * 与分页同一段筛选下的状态分布（不含 status 条件），供页面上的计数条点击筛选
     */
    AiTaskStatusCountDTO statusCount(AiTaskLogQueryVO query);
}
