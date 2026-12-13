package com.supplychain.module.product.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import jakarta.validation.constraints.Min;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 商品实体类
 * 对应 product 表，统一管理商品档案，作为全平台唯一数据源
 *
 * @author supply-chain
 * @since 2026-06-19
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("product")
public class Product extends BaseEntity {

    /**
     * 商品编码
     */
    @TableField("product_code")
    private String productCode;

    /**
     * 商品名称
     */
    @TableField("product_name")
    private String productName;

    /**
     * 品牌
     */
    @TableField("brand")
    private String brand;

    /**
     * 规格型号
     */
    @TableField("specification")
    private String specification;

    /**
     * 单位（如：个、箱、kg）
     */
    @TableField("unit")
    private String unit;

    /**
     * 所属分类ID（关联product_category）
     */
    @TableField("category_id")
    private Long categoryId;

    /**
     * 参考进价
     */
    @TableField("reference_price")
    private BigDecimal referencePrice;

    /**
     * 保质期天数；为空表示收货时不自动推算有效期
     */
    @Min(value = 1, message = "保质期天数至少为 1 天")
    @TableField("valid_days")
    private Integer validDays;

    /**
     * 商品状态：0-上架 1-下架
     */
    @TableField("status")
    private String status;

    /**
     * 备注
     */
    @TableField("remark")
    private String remark;


    /**
     * 分类名称（前端展示用，关联查询）
     */
    @TableField(exist = false)
    private String categoryName;

    /**
     * 供应商数量（前端展示用，统计查询）
     */
    @TableField(exist = false)
    private Integer supplierCount;
}
