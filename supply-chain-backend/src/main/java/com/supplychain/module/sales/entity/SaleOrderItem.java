package com.supplychain.module.sales.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 销售明细实体类，对应 sale_order_item 表
 * cost_unit / cost_amount 是出库时点的成本快照，毛利报表只读这两个字段，不再回查流水
 *
 * @author supply-chain
 * @since 2026-11-30
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sale_order_item")
public class SaleOrderItem extends BaseEntity {

    /**
     * 销售单ID（关联sale_order）
     */
    @TableField("order_id")
    private Long orderId;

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
     * 销售数量
     */
    @TableField("qty")
    private BigDecimal qty;

    /**
     * 成交单价（折前）
     */
    @TableField("sale_price")
    private BigDecimal salePrice;

    /**
     * 折前金额 = 数量 × 成交单价
     */
    @TableField("gross_amount")
    private BigDecimal grossAmount;

    /**
     * 行折扣，含整单折扣按比例分摊的部分
     */
    @TableField("discount_amount")
    private BigDecimal discountAmount;

    /**
     * 行净销售额
     */
    @TableField("net_amount")
    private BigDecimal netAmount;

    /**
     * 销售成本单价：出库前移动加权均价快照
     */
    @TableField("cost_unit")
    private BigDecimal costUnit;

    /**
     * 销售成本金额 = 数量 × 成本单价
     */
    @TableField("cost_amount")
    private BigDecimal costAmount;

    /**
     * 备注
     */
    @TableField("remark")
    private String remark;
}
