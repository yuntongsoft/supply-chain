package com.supplychain.module.purchase.vo;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 补货策略新增/编辑入参。范围命中哪一行就整行生效，因此保存时不允许
 * 同一 (scope_type, scope_id) 出现两条未删除记录。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Data
public class ReplenishmentPolicySaveVO {

    /** 为空时新增，否则编辑 */
    private Long id;

    /** 0-全局 1-门店 2-分类 3-商品 */
    @NotNull(message = "范围类型不能为空")
    @Min(value = 0, message = "范围类型不合法")
    @Max(value = 3, message = "范围类型不合法")
    private Integer scopeType;

    /** 全局固定为 0，其余为门店/分类/商品 ID */
    private Long scopeId;

    @NotNull(message = "销售回溯天数不能为空")
    @Min(value = 1, message = "销售回溯天数至少 1 天")
    @Max(value = 365, message = "销售回溯天数最多 365 天")
    private Integer lookbackDays;

    @NotNull(message = "补货复核周期不能为空")
    @Min(value = 0, message = "补货复核周期不能为负")
    @Max(value = 365, message = "补货复核周期最多 365 天")
    private Integer reviewDays;

    @NotNull(message = "目标服务水平不能为空")
    @DecimalMin(value = "50", message = "目标服务水平至少 50%")
    @DecimalMax(value = "99.9", message = "目标服务水平最多 99.9%")
    private BigDecimal serviceLevel;

    /** 为空表示按整件向上取整 */
    @DecimalMin(value = "0", message = "最小起订量不能为负")
    private BigDecimal minOrderQty;

    @NotNull(message = "忽略冷却天数不能为空")
    @Min(value = 1, message = "忽略冷却天数至少 1 天")
    @Max(value = 365, message = "忽略冷却天数最多 365 天")
    private Integer ignoreCooldownDays;

    @NotNull(message = "启用状态不能为空")
    @Min(value = 0, message = "启用状态不合法")
    @Max(value = 1, message = "启用状态不合法")
    private Integer enabled;

    private String remark;
}
