package com.supplychain.module.sales.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 销售退货明细实体类，对应 sale_return_item 表
 * 绑定原销售明细，冲减成本取原行 cost_unit，保证毛利能按原单回退
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sale_return_item")
public class SaleReturnItem extends BaseEntity {

    /**
     * 退货单ID（关联sale_return_order）
     */
    @TableField("return_order_id")
    private Long returnOrderId;

    /**
     * 原销售明细ID（关联sale_order_item）
     */
    @TableField("sale_item_id")
    private Long saleItemId;

    /**
     * 商品ID（关联product）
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
     * 规格快照
     */
    @TableField("specification")
    private String specification;

    /**
     * 计量单位快照
     */
    @TableField("unit")
    private String unit;

    /**
     * 退货数量
     */
    @TableField("qty")
    private BigDecimal qty;

    /**
     * 退款单价，取原销售明细净额单价
     */
    @TableField("refund_price")
    private BigDecimal refundPrice;

    /**
     * 退款金额
     */
    @TableField("refund_amount")
    private BigDecimal refundAmount;

    /**
     * 冲减成本单价，取原销售明细成本单价
     */
    @TableField("cost_unit")
    private BigDecimal costUnit;

    /**
     * 冲减成本金额
     */
    @TableField("cost_amount")
    private BigDecimal costAmount;

    /**
     * 备注
     */
    @TableField("remark")
    private String remark;
}
