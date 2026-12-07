package com.supplychain.module.purchase.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 补货策略实体，对应 replenishment_policy 表。
 * 范围优先级由服务层按 商品 > 分类 > 门店 > 全局 解析，表里只存各自的值。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("replenishment_policy")
public class ReplenishmentPolicy extends BaseEntity {

    /** 0-全局 1-门店 2-分类 3-商品 */
    @TableField("scope_type")
    private Integer scopeType;

    /** 全局固定为 0 */
    @TableField("scope_id")
    private Long scopeId;

    @TableField("lookback_days")
    private Integer lookbackDays;

    @TableField("review_days")
    private Integer reviewDays;

    /** 目标服务水平（%）：90 取 Z=1.28，95 取 Z=1.65 */
    @TableField("service_level")
    private BigDecimal serviceLevel;

    @TableField("min_order_qty")
    private BigDecimal minOrderQty;

    @TableField("ignore_cooldown_days")
    private Integer ignoreCooldownDays;

    @TableField("enabled")
    private Integer enabled;

    @TableField("remark")
    private String remark;
}
