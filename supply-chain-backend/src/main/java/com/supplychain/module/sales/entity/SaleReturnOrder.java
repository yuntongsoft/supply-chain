package com.supplychain.module.sales.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 销售退货单实体类，对应 sale_return_order 表
 * 退货按原销售明细冲减收入与成本，库存侧写类型 16 入库流水
 *
 * @author supply-chain
 * @since 2026-11-30
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sale_return_order")
public class SaleReturnOrder extends BaseEntity {

    /**
     * 退货单号，前缀 SR
     */
    @TableField("return_no")
    private String returnNo;

    /**
     * 门店ID（关联store）
     */
    @TableField("store_id")
    private Long storeId;

    /**
     * 原销售单ID（关联sale_order）
     */
    @TableField("sale_order_id")
    private Long saleOrderId;

    /**
     * 退货业务时间，毛利按此归期
     */
    @TableField("return_time")
    private LocalDateTime returnTime;

    /**
     * 状态：0-生效 1-已作废
     */
    @TableField("status")
    private String status;

    /**
     * 退货数量合计
     */
    @TableField("total_qty")
    private BigDecimal totalQty;

    /**
     * 退款金额，按原行净额单价
     */
    @TableField("refund_amount")
    private BigDecimal refundAmount;

    /**
     * 退货成本合计，取原销售明细成本
     */
    @TableField("total_cost_amount")
    private BigDecimal totalCostAmount;

    /**
     * 退货原因
     */
    @TableField("reason")
    private String reason;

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
