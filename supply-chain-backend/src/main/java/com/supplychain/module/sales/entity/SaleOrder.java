package com.supplychain.module.sales.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 销售单实体类，对应 sale_order 表
 * 提交即生效：同一事务里扣减门店仓库存并写类型 15 流水，出库成本快照到明细
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sale_order")
public class SaleOrder extends BaseEntity {

    /**
     * 销售单号，前缀 SO
     */
    @TableField("sale_no")
    private String saleNo;

    /**
     * 门店ID（关联store）
     */
    @TableField("store_id")
    private Long storeId;

    /**
     * 出库门店仓ID（关联wms_warehouse），由门店带出
     */
    @TableField("warehouse_id")
    private Long warehouseId;

    /**
     * 销售业务时间，毛利按此归期
     */
    @TableField("sale_time")
    private LocalDateTime saleTime;

    /**
     * 来源：manual-总部代登记 store-门店登记 import-外部导入
     */
    @TableField("source_type")
    private String sourceType;

    /**
     * 外部单号，导入幂等键；手工登记为空
     */
    @TableField("external_no")
    private String externalNo;

    /**
     * 状态：0-生效 1-已作废
     */
    @TableField("status")
    private String status;

    /**
     * 销售数量合计，商品单位不统一，仅作账面登记
     */
    @TableField("total_qty")
    private BigDecimal totalQty;

    /**
     * 销售金额（折前）
     */
    @TableField("gross_amount")
    private BigDecimal grossAmount;

    /**
     * 折扣合计
     */
    @TableField("discount_amount")
    private BigDecimal discountAmount;

    /**
     * 净销售额 = 折前金额 − 折扣
     */
    @TableField("net_amount")
    private BigDecimal netAmount;

    /**
     * 销售成本合计，出库时点移动加权均价快照
     */
    @TableField("total_cost_amount")
    private BigDecimal totalCostAmount;

    /**
     * 登记人ID
     */
    @TableField("operator_id")
    private Long operatorId;

    /**
     * 登记人名称快照
     */
    @TableField("operator_name")
    private String operatorName;

    /**
     * 作废时间
     */
    @TableField("void_time")
    private LocalDateTime voidTime;

    /**
     * 作废人ID
     */
    @TableField("void_id")
    private Long voidId;

    /**
     * 作废人名称
     */
    @TableField("void_name")
    private String voidName;

    /**
     * 作废原因
     */
    @TableField("void_reason")
    private String voidReason;

    /**
     * 备注
     */
    @TableField("remark")
    private String remark;
}
