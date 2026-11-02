package com.supplychain.module.purchase.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 要货单明细实体类
 * 对应 purchase_request_item 表，记录要货单中的具体商品及数量
 *
 * @author supply-chain
 * @since 2026-06-24
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("purchase_request_item")
public class PurchaseRequestItem extends BaseEntity {

    /**
     * 要货单ID（关联purchase_request）
     */
    @TableField("request_id")
    private Long requestId;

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
     * 要货数量
     */
    @TableField("quantity")
    private BigDecimal quantity;

    /**
     * 参考单价
     */
    @TableField("reference_price")
    private BigDecimal referencePrice;

    /**
     * 备注
     */
    @TableField("remark")
    private String remark;

    /**
     * 供应商名称（非数据库字段，关联查询后填充）
     */
    @TableField(exist = false)
    private String supplierName;
}
