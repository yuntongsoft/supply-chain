package com.supplychain.module.purchase.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 补货计算的日净需求行：销售为正、退货为负，按日历日聚合
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Data
public class ReplenishmentDailyRowDTO {

    private Long storeId;

    private Long productId;

    private LocalDate day;

    private BigDecimal qty;
}
