package com.supplychain.module.purchase.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 需求汇总明细实体类
 * 对应 demand_aggregate_item 表，记录汇总需求中的具体商品及汇总数量
 *
 * @author supply-chain
 * @since 2026-06-08
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("demand_aggregate_item")
public class DemandAggregateItem extends BaseEntity {

    /**
     * 需求汇总ID（关联demand_aggregate）
     */
    @TableField("aggregate_id")
    private Long aggregateId;

    /**
     * 要货单明细ID（关联purchase_request_item）
     * 用于追踪该商品来自哪个要货单
     */
    @TableField("request_item_id")
    private Long requestItemId;

    /**
     * 要货单ID（关联purchase_request）
     * 用于查询该商品属于哪个要货单
     */
    @TableField("request_id")
    private Long requestId;

    /**
     * 门店ID（关联store）
     * 用于查询该商品属于哪个门店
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
     * 汇总总数量
     */
    @TableField("total_quantity")
    private BigDecimal totalQuantity;

    /**
     * 已被直接采购占用的数量（含待审核单据），剩余需求 = totalQuantity - 本列
     */
    @TableField("purchased_quantity")
    private BigDecimal purchasedQuantity;

    /**
     * 询价状态：0-待询价 1-已询价 2-已采购
     */
    @TableField("inquiry_status")
    private String inquiryStatus;

    /**
     * 商品分类名称（非数据库字段）
     */
    @TableField(exist = false)
    private String categoryName;

    /**
     * 需求门店数（非数据库字段）
     */
    @TableField(exist = false)
    private Integer storeCount;

    /**
     * 合并前的需求明细ID列表（非数据库字段，按门店合并时使用）
     */
    @TableField(exist = false)
    private java.util.List<Long> demandItemIds;

    /**
     * 剩余需求 = 总需求 − 已直接采购量，询价建单与评标门店分配都用它做分母，
     * 否则部分直采过的需求会被重复询价、超量定标
     */
    public BigDecimal remainingQuantity() {
        BigDecimal total = totalQuantity != null ? totalQuantity : BigDecimal.ZERO;
        BigDecimal purchased = purchasedQuantity != null ? purchasedQuantity : BigDecimal.ZERO;
        BigDecimal remaining = total.subtract(purchased);
        return remaining.compareTo(BigDecimal.ZERO) > 0 ? remaining : BigDecimal.ZERO;
    }

}
