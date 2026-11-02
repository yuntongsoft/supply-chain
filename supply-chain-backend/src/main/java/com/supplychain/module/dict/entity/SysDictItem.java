package com.supplychain.module.dict.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 数据字典项实体类
 * 对应 sys_dict_item 表，存储字典分类下的具体字典项
 *
 * @author supply-chain
 * @since 2026-05-29
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_dict_item")
public class SysDictItem extends BaseEntity {

    /**
     * 所属字典分类ID（关联sys_dict_category）
     */
    @TableField("category_id")
    private Long categoryId;

    /**
     * 字典项标签（展示名称）
     */
    @TableField("item_label")
    private String itemLabel;

    /**
     * 字典项值
     */
    @TableField("item_value")
    private String itemValue;

    /**
     * 字典项编码
     */
    @TableField("item_code")
    private String itemCode;

    /**
     * 排序号
     */
    @TableField("sort_order")
    private Integer sortOrder;

    /**
     * 状态：0-启用 1-禁用
     */
    @TableField("status")
    private String status;

    /**
     * 备注说明
     */
    @TableField("remark")
    private String remark;

}
