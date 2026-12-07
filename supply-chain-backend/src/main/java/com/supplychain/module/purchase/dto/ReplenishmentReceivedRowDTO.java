package com.supplychain.module.purchase.dto;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 期间收货行：实收与破损分开累加，破损是实收里不可销售的部分
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Data
public class ReplenishmentReceivedRowDTO {

    private Long storeId;

    private Long productId;

    private BigDecimal actualQty;

    private BigDecimal damagedQty;
}
