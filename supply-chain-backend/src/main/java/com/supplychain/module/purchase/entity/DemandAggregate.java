package com.supplychain.module.purchase.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.List;

/**
 * 需求汇总实体类
 * 对应 demand_aggregate 表，管理后台汇总多门店同款商品后的统一采购需求
 *
 * @author supply-chain
 * @since 2026-06-24
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("demand_aggregate")
public class DemandAggregate extends BaseEntity {

    /**
     * 汇总编号
     */
    @TableField("aggregate_no")
    private String aggregateNo;

    /**
     * 汇总说明
     */
    @TableField("remark")
    private String remark;

    /**
     * 需求汇总明细列表（非数据库字段）
     */
    @TableField(exist = false)
    private List<DemandAggregateItem> items;
}
