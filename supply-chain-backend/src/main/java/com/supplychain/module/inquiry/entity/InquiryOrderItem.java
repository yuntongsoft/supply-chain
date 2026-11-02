package com.supplychain.module.inquiry.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 询价单明细实体类
 * 对应 inquiry_order_item 表，记录询价单中的具体商品明细
 *
 * @author supply-chain
 * @since 2026-06-19
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("inquiry_order_item")
public class InquiryOrderItem extends BaseEntity {

    /**
     * 询价单ID（关联inquiry_order）
     */
    @TableField("inquiry_id")
    private Long inquiryId;

    /**
     * 需求汇总明细ID列表（JSON数组格式）
     * 用于追溯该询价商品来自哪些门店的汇总明细
     * 示例: "[1, 2, 3]" 表示来自3个门店的汇总明细
     */
    @TableField("aggregate_item_ids")
    private String aggregateItemIds;

    /**
     * 商品ID（关联product）
     */
    @TableField("product_id")
    private Long productId;

    /**
     * 商品名称
     */
    @TableField("product_name")
    private String productName;

    /**
     * 商品编码
     */
    @TableField("product_code")
    private String productCode;

    /**
     * 规格
     */
    @TableField("specification")
    private String specification;

    /**
     * 单位
     */
    @TableField("unit")
    private String unit;

    /**
     * 询价数量
     */
    @TableField("quantity")
    private BigDecimal quantity;
}
