package com.supplychain.module.dashboard.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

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

    @Schema(description = "日期列表")
    private List<String> dates;

    @Schema(description = "金额列表")
    private List<Integer> amounts;

    @Schema(description = "数量列表")
    private List<Integer> quantities;
}
