package com.supplychain.module.purchase.dto;

import lombok.Data;

import java.time.LocalDate;

/**
 * 门店商品的首次销售日期，用来判断历史天数是否够 14 天
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Data
public class ReplenishmentFirstSaleRowDTO {

    private Long storeId;

    private Long productId;

    private LocalDate firstDate;
}
