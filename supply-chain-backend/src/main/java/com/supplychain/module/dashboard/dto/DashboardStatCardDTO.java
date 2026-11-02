package com.supplychain.module.dashboard.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 首页统计卡片 DTO
 *
 * @author supply-chain
 * @since 2026-06-23
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "首页统计卡片")
public class DashboardStatCardDTO {

    @Schema(description = "标签")
    private String label;

    @Schema(description = "数值")
    private Integer value;

    @Schema(description = "颜色")
    private String color;

    @Schema(description = "底部说明")
    private String footer;
}
