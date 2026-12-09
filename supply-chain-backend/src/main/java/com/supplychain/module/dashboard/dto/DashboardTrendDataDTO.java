package com.supplychain.module.dashboard.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/**
 * 首页趋势数据 DTO
 *
 * @author supply-chain
 * @since 2026-06-24
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "首页趋势数据")
public class DashboardTrendDataDTO {

    @Schema(description = "横轴刻度，按日形如 12-03，按月形如 2026-12")
    private List<String> dates;

    @Schema(description = "采购金额")
    private List<BigDecimal> amounts;

    @Schema(description = "采购单数")
    private List<Integer> quantities;

    @Schema(description = "聚合粒度：day/month")
    private String granularity;
}
