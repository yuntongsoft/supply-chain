package com.supplychain.module.inquiry.vo;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 报价选中/取消请求VO
 *
 * @author supply-chain
 * @since 2026-06-11
 */
@Data
public class QuoteSelectVO {

    /**
     * 报价单ID
     */
    @NotNull(message = "报价单ID不能为空")
    private Long quoteId;

    /**
     * 商品ID
     */
    @NotNull(message = "商品ID不能为空")
    private Long productId;

    /**
     * 采购数量
     */
    private Integer purchaseQuantity;

    /**
     * 本次定标是否是按 AI 评标草稿提交的：不带就是纯人工定标，行为与 AI 上线前一致
     */
    private Long aiTaskId;
}