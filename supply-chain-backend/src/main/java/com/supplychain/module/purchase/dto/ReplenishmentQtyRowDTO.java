package com.supplychain.module.purchase.dto;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 库存可用量行：quantity − locked_qty，按门店与商品聚合
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Data
public class ReplenishmentQtyRowDTO {

    private Long storeId;

    private Long productId;

    private BigDecimal qty;
}
