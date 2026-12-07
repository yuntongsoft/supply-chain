package com.supplychain.module.purchase.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 补货策略列表行。scopeName 由服务层一次性解析，前端不必为每条策略再查门店/分类/商品。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Data
public class ReplenishmentPolicyDTO {

    private Long id;

    /** 0-全局 1-门店 2-分类 3-商品 */
    private Integer scopeType;

    private Long scopeId;

    /** 范围对象名称；范围对象已被删除时退回「范围 #ID」 */
    private String scopeName;

    private Integer lookbackDays;

    private Integer reviewDays;

    private BigDecimal serviceLevel;

    private BigDecimal minOrderQty;

    private Integer ignoreCooldownDays;

    private Integer enabled;

    private String remark;

    private LocalDateTime updateTime;
}
