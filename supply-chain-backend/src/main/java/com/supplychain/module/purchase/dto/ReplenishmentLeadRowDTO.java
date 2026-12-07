package com.supplychain.module.purchase.dto;

import lombok.Data;

/**
 * 历史供货周期样本：发货时间到收货时间的天数，脏值已在 SQL 侧剔除
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Data
public class ReplenishmentLeadRowDTO {

    private Long storeId;

    private Long productId;

    private Integer days;
}
