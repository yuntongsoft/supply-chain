package com.supplychain.module.purchase.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 采购单明细实体类
 * 对应 purchase_order_item 表，记录采购单中按门店拆分的商品明细
 *
 * @author supply-chain
 * @since 2026-06-11
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("purchase_order_item")
public class PurchaseOrderItem extends BaseEntity {

    /**
     * 采购单ID（关联purchase_order）
     */
    @TableField("order_id")
    private Long orderId;

    /**
     * 报价明细ID（关联quote_item）
     * 用于追溯该采购商品来自哪个中标报价
     */
    @TableField("quote_item_id")
    private Long quoteItemId;

    /**
     * 核销的需求汇总明细ID（关联demand_aggregate_item）
     * 总部直接采购从要货汇总带出商品时落，询价定标生成的明细为空
     */
    @TableField("agg_item_id")
    private Long aggItemId;

    /**
     * 门店ID（关联store）
     */
    @TableField("store_id")
    private Long storeId;

    /**
     * 门店名称
     */
    @TableField("store_name")
    private String storeName;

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
     * 采购数量
     */
    @TableField("quantity")
    private BigDecimal quantity;

    /**
     * 采购单价
     */
    @TableField("unit_price")
    private BigDecimal unitPrice;

    /**
     * 小计金额
     */
    @TableField("subtotal")
    private BigDecimal subtotal;

    /**
     * 门店地址
     */
    @TableField("store_address")
    private String storeAddress;

    /**
     * 配货状态（0-待收货，1-已收货，2.部分收货 3.异常）
     */
    @TableField("picking_status")
    private String pickingStatus;

    /**
     * 实际配货数量
     */
    @TableField("picked_quantity")
    private BigDecimal pickedQuantity;

    /**
     * 实际发货数量
     */
    @TableField("actual_shipped_quantity")
    private BigDecimal actualShippedQuantity;

}
