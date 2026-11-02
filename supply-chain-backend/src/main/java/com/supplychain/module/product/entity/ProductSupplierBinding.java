package com.supplychain.module.product.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 商品-供应商绑定关系实体类
 * 对应 product_supplier_binding 表，建立商品与供应商的供货关系，支持主供/备选设置
 *
 * @author supply-chain
 * @since 2026-07-20
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("product_supplier_binding")
public class ProductSupplierBinding extends BaseEntity {

    /**
     * 商品ID（关联product）
     */
    @TableField("product_id")
    private Long productId;

    /**
     * 供应商ID（关联supplier）
     */
    @TableField("supplier_id")
    private Long supplierId;

    /**
     * 供应商类型：0-主供 1-备选
     */
    @TableField("supplier_type")
    private String supplierType;

    /**
     * 供货价
     */
    @TableField("supply_price")
    private java.math.BigDecimal supplyPrice;

    /**
     * 供货周期（天）
     */
    @TableField("supply_cycle")
    private Integer supplyCycle;

    /**
     * 状态：0-启用 1-禁用
     */
    @TableField("status")
    private String status;

    /**
     * 备注
     */
    @TableField("remark")
    private String remark;

}
