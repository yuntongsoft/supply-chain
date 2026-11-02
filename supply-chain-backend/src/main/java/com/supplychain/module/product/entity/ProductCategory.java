package com.supplychain.module.product.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.List;

/**
 * 商品分类实体类
 * 对应 product_category 表，定义多级商品分类体系
 *
 * @author supply-chain
 * @since 2026-07-20
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("product_category")
public class ProductCategory extends BaseEntity {

    /**
     * 分类名称
     */
    @TableField("category_name")
    @JsonProperty("categoryName")
    private String categoryName;

    /**
     * 分类编码
     */
    @TableField("category_code")
    @JsonProperty("categoryCode")
    private String categoryCode;

    /**
     * 父分类ID（顶级分类为0）
     */
    @TableField("parent_id")
    @JsonProperty("parentId")
    private Long parentId;

    /**
     * 层级：1-一级 2-二级 3-三级
     */
    @TableField("level")
    @JsonProperty("level")
    private Integer level;

    /**
     * 排序号
     */
    @TableField("sort_order")
    @JsonProperty("sortOrder")
    private Integer sortOrder;

    /**
     * 图标
     */
    @TableField("icon")
    @JsonProperty("icon")
    private String icon;

    /**
     * 状态：0-启用 1-禁用
     */
    @TableField("status")
    @JsonProperty("status")
    private String status;

    /**
     * 子分类列表（非数据库字段）
     */
    @TableField(exist = false)
    private List<ProductCategory> children;

    /**
     * 树形展示标签（非数据库字段，用于前端el-tree组件）
     */
    @TableField(exist = false)
    private String label;

    /**
     * 父分类名称（非数据库字段，用于列表展示）
     */
    @TableField(exist = false)
    private String parentName;
}
