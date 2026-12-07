package com.supplychain.module.purchase.dto;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 审批风险的量值行：既承载「历史单次要多少」（docCount 为样本单数），也承载「期间净卖了多少」
 * （docCount 无用）。历史均值必须带样本数，否则一单历史就能撑起「超历史」结论。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Data
public class ApprovalQtyRowDTO {

    private Long storeId;

    private Long productId;

    private Long docCount;

    private BigDecimal qty;
}
