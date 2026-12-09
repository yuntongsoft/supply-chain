package com.supplychain.module.dashboard.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * 首页分类数据项 DTO
 *
 * @author supply-chain
 * @since 2026-06-23
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "首页分类数据项")
public class DashboardCategoryItemDTO {

    @Schema(description = "分类名称")
    private String name;

    @Schema(description = "采购金额")
    private BigDecimal value;

    @Schema(description = "覆盖订单数")
    private Integer orderCount;
}
