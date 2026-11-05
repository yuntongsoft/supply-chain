package com.supplychain.module.purchase.support;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 报价明细中保存的门店分配信息
 *
 * @author supply-chain
 * @since 2026-11-05
 */
@Data
public class StoreAllocation {

    /** 门店 ID */
    private Long storeId;
    /** 门店名称 */
    private String storeName;
    /** 门店地址，解析后由调用方批量补全 */
    private String storeAddress;
    /** 分配给该门店的数量 */
    private BigDecimal quantity;
}
