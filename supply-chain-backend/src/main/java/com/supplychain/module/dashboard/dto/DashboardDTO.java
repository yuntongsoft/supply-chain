package com.supplychain.module.dashboard.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 首页看板完整数据 DTO
 *
 * @author supply-chain
 * @since 2026-06-18
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "首页看板完整数据")
public class DashboardDTO {

    @Schema(description = "统计卡片列表，按 group 分组")
    private List<DashboardStatCardDTO> cards;

    @Schema(description = "待处理事项列表")
    private List<DashboardPendingItemDTO> pendingList;

    @Schema(description = "趋势数据")
    private DashboardTrendDataDTO trendData;

    @Schema(description = "品类金额分布")
    private List<DashboardCategoryItemDTO> categoryData;

    @Schema(description = "实际生效的统计区间，形如 2026-12-01 ~ 2026-12-09")
    private String windowLabel;

    @Schema(description = "任一数据块取数失败时为真")
    private Boolean degraded;

    @Schema(description = "取数失败的数据块标识，界面据此说明是哪几块没取到")
    private List<String> degradedModules;
}
