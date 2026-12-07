package com.supplychain.module.purchase.service;

import com.supplychain.module.purchase.dto.ReplenishmentSuggestionStoreDTO;

import java.util.List;
import java.util.Map;

/**
 * 补货建议在门店端的读取与采纳回写。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
public interface ReplenishmentSuggestionService {

    /**
     * 本门店最近一次测算的建议行，供「按建议填充」使用
     */
    List<ReplenishmentSuggestionStoreDTO> listForStore(Long storeId);

    /**
     * 在要货单创建事务内把建议行置为已采纳，提交后按建议行落库的 ai_task_id 回写批量日志
     *
     * @param suggestionByProduct 明细商品 ID → 建议行 ID，可为空
     * @param requestId           新建要货单 ID
     */
    void adopt(Long storeId, Long operatorId, Map<Long, Long> suggestionByProduct, Long requestId);

    /**
     * 要货单撤回或驳回后把该单采纳的建议行退回待处理，释放同商品再次生成
     */
    void invalidateByRequest(Long storeId, Long requestId, String reason);
}
