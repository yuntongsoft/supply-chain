package com.supplychain.module.wms.dto;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 库存变动的逐批次明细：一笔变动跨多个批次扣减时，每个批次对应一行
 *
 * @author supply-chain
 * @since 2026-12-12
 */
@Data
@Builder
public class InventoryMoveLine {

    /**
     * 批次号，空为未分批
     */
    private String batchNo;

    /**
     * 生产日期
     */
    private LocalDate productionDate;

    /**
     * 有效期至
     */
    private LocalDate expiryDate;

    /**
     * 批次原供应商，调拨时随批次带到调入仓
     */
    private Long supplierId;

    /**
     * 带符号变动数量：入库为正、出库为负
     */
    private BigDecimal changeQty;

    /**
     * 批次变动前数量
     */
    private BigDecimal beforeQty;

    /**
     * 批次变动后数量
     */
    private BigDecimal afterQty;

    /**
     * 批次成本单价
     */
    private BigDecimal unitCost;

    /**
     * 批次成本金额，带符号
     */
    private BigDecimal costAmount;
}
