package com.supplychain.module.inquiry.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import com.supplychain.common.handler.LongListTypeHandler;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.util.List;

/**
 * 报价明细实体类
 * 对应 quote_item 表，供应商对询价单中每个单品的具体报价
 *
 * @author supply-chain
 * @since 2026-06-16
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value ="quote_item",autoResultMap = true)
public class QuoteItem extends BaseEntity {

    /**
     * 报价单ID（关联quote）
     */
    @TableField("quote_id")
    private Long quoteId;

    /**
     * 询价单明细ID（关联inquiry_order_item）
     */
    @TableField("inquiry_item_id")
    private Long inquiryItemId;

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
     * 报价单价
     */
    @TableField("unit_price")
    private BigDecimal unitPrice;

    /**
     * 报价数量
     */
    @TableField("quantity")
    private BigDecimal quantity;

    /**
     * 最大供货数量（供应商填写的最大可供应数量）
     */
    @TableField("max_supply_quantity")
    private BigDecimal maxSupplyQuantity;

    /**
     * 实际采购数量
     */
    @TableField("purchase_quantity")
    private BigDecimal purchaseQuantity;

    /**
     * 采购单价（中标后总部核定的采购单价）
     */
    @TableField("purchase_price")
    private BigDecimal purchasePrice;

    /**
     * 实际供货数量
     */
    @TableField("actual_supply_quantity")
    private BigDecimal actualSupplyQuantity;

    /**
     * 报价小计
     */
    @TableField("subtotal")
    private BigDecimal subtotal;


    /**
     * 质保方案
     */
    @TableField("warranty")
    private String warranty;

    /** 商品图片 ID 列表 */
    @TableField(typeHandler = LongListTypeHandler.class)
    private List<Long> productImage;


    /** 商品视频 ID 列表 */
    @TableField(typeHandler = LongListTypeHandler.class)
    private List<Long> productVideo;
    /**
     * 备注
     */
    @TableField("remark")
    private String remark;

    /**
     * 报价状态（商品级别）：0-待评标 1-已中标 2-未中标
     */
    @TableField("status")
    private String status;

    /**
     * 门店分配信息（JSON格式）
     * 存储评标时确定的该供应商对各门店的供应数量
     * 示例: [{"storeId":1,"storeName":"门店A","quantity":30},{"storeId":2,"storeName":"门店B","quantity":50}]
     */
    @TableField("store_allocations")
    private String storeAllocations;
}
