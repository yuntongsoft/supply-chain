package com.supplychain.module.system.service;

import com.supplychain.common.ai.AiEnd;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.system.dto.AiDraftDTO;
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

    /**
     * 业务页重开时回查最近一条未处置的草稿（status=1）：只读，不产生新的 ai_task_log 行，
     * 所以调用方可以用 GET。记账细节留在 module.system，业务模块不直接持有 AiTaskLedger。
     *
     * @param end 发起端；同一个环节被两端各自起草时（异常回复）必须带上，否则回查会拿到另一端的正文
     * @return 没有草稿（未生成、已采纳、已忽略、表未迁移）时返回 null
     */
    AiDraftDTO latestDraft(AiTaskType task, String bizType, Long bizId, AiEnd end);
}
