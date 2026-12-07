package com.supplychain.module.purchase.dto;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 未完结采购明细的收货行：同一 orderItemId 的多条收货由引擎按累计口径相加，
 * 采购明细没有累计收货列，不能只取最近一次
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Data
public class ReplenishmentPendingRowDTO {

    private Long storeId;

    private Long productId;

    private Long orderItemId;

    private BigDecimal orderedQty;

    private BigDecimal actualQty;
}
