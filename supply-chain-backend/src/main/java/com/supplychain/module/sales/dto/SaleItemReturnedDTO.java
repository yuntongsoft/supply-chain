package com.supplychain.module.sales.dto;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 原销售明细的已退数量
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@Data
public class SaleItemReturnedDTO {

    private Long saleItemId;

    private BigDecimal qty;

    /** 已退金额，整行退完时用它做尾差归位 */
    private BigDecimal refundAmount;

    /** 已冲减成本，整行退完时用它做尾差归位 */
    private BigDecimal costAmount;
}
