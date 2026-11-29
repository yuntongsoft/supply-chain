package com.supplychain.module.wms.dto;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 库存变动结果：变动后数量与本次成本快照
 * 成本金额与流水一致，入库为正、出库为负
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@Data
@Builder
public class InventoryMoveResult {

    /**
     * 变动后的库存数量
     */
    private BigDecimal afterQty;

    /**
     * 本次变动的成本单价：入库取入账后均价，出库取出库前均价
     */
    private BigDecimal unitCost;

    /**
     * 本次变动的成本金额，带符号
     */
    private BigDecimal costAmount;
}
