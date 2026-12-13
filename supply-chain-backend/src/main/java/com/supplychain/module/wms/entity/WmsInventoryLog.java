package com.supplychain.module.wms.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 库存流水实体类，对应 wms_inventory_log 表
 * 库存行的数量应恒等于该仓库+商品+批次全部流水 change_qty 之和，账实核对以此为准
 *
 * @author supply-chain
 * @since 2026-11-18
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("wms_inventory_log")
public class WmsInventoryLog extends BaseEntity {

    /**
     * 仓库ID（关联wms_warehouse）
     */
    @TableField("warehouse_id")
    private Long warehouseId;

    /**
     * 门店ID（关联store），冗余自仓库，便于门店端免联表查询
     */
    @TableField("store_id")
    private Long storeId;

    /**
     * 商品ID（关联product），与 warehouseId、batchNo 共同定位受影响的库存行
     */
    @TableField("product_id")
    private Long productId;

    /**
     * 商品编码快照
     */
    @TableField("product_code")
    private String productCode;

    /**
     * 商品名称快照
     */
    @TableField("product_name")
    private String productName;

    /**
     * 计量单位（字典 product_unit），本表三个数量字段均以该单位计量
     */
    @TableField("unit")
    private String unit;

    /**
     * 批次号快照
     */
    @TableField("batch_no")
    private String batchNo;

    /**
     * 生产日期快照
     */
    @TableField("production_date")
    private LocalDate productionDate;

    /**
     * 有效期快照
     */
    @TableField("expiry_date")
    private LocalDate expiryDate;

    /**
     * 原供应商快照
     */
    @TableField("supplier_id")
    private Long supplierId;

    /**
     * 变动类型：1-6、14、16 为入库方向，7-13、15 为出库方向，与 StatusEnum.WmsChangeType 一致
     */
    @TableField("change_type")
    private String changeType;

    /**
     * 带符号变动数量：入库为正、出库为负
     */
    @TableField("change_qty")
    private BigDecimal changeQty;

    /**
     * 变动前数量
     */
    @TableField("before_qty")
    private BigDecimal beforeQty;

    /**
     * 变动后数量，满足 afterQty = beforeQty + changeQty
     */
    @TableField("after_qty")
    private BigDecimal afterQty;

    /**
     * 本次变动的成本单价：入库取入账后的移动加权平均，出库取出库前均价
     */
    @TableField("unit_cost")
    private BigDecimal unitCost;

    /**
     * 成本金额 = changeQty × unitCost，入库为正、出库为负
     */
    @TableField("cost_amount")
    private BigDecimal costAmount;

    /**
     * 来源单据类型：wms_inbound_order-入库单 init-期初回补入库单
     */
    @TableField("source_type")
    private String sourceType;

    /**
     * 来源单据ID，与 sourceType 一起指向 wms_inbound_order 的主键
     */
    @TableField("source_id")
    private Long sourceId;

    /**
     * 来源单据编号，即入库单号
     */
    @TableField("source_no")
    private String sourceNo;

    /**
     * 来源单据明细ID；真实出库流水指向原明细，退货与作废按此回到原批次
     */
    @TableField("source_item_id")
    private Long sourceItemId;

    /**
     * 该流水已恢复数量：NULL 表示历史行额度未核实，0 表示有明细可恢复但尚未恢复
     */
    @TableField("restored_qty")
    private BigDecimal restoredQty;

    /**
     * 恢复关联的原出库流水ID
     */
    @TableField("original_log_id")
    private Long originalLogId;

    /**
     * 恢复动作ID，与 originalLogId 组成同一动作唯一约束
     */
    @TableField("restore_action_id")
    private Long restoreActionId;

    /**
     * 操作人ID
     */
    @TableField("operator_id")
    private Long operatorId;

    /**
     * 操作人名称快照
     */
    @TableField("operator_name")
    private String operatorName;

    /**
     * 操作时间，取业务发生时间（收货完成时间），期初回补取原收货时间
     */
    @TableField("operate_time")
    private LocalDateTime operateTime;

    /**
     * 备注，如「采购收货入库」「期初回补」
     */
    @TableField("remark")
    private String remark;
}
