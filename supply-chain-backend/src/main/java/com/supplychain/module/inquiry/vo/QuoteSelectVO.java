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
}