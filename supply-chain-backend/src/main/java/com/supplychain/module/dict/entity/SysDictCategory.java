package com.supplychain.module.dict.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 数据字典分类实体类
 * 对应 sys_dict_category 表，管理字典分类，如单据状态、业务类型等
 *
 * @author supply-chain
 * @since 2026-05-28
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_dict_category")
public class SysDictCategory extends BaseEntity {

    /**
     * 分类编码（唯一标识）
     */
    @TableField("category_code")
    private String categoryCode;

    /**
     * 分类名称
     */
    @TableField("category_name")
    private String categoryName;

    /**
     * 分类描述
     */
    @TableField("description")
    private String description;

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
}
