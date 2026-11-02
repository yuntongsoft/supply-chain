package com.supplychain.module.dashboard.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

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

    @Schema(description = "数值")
    private Integer value;

    @Schema(description = "样式")
    private CategoryItemStyleDTO itemStyle;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "分类项样式")
    public static class CategoryItemStyleDTO {
        @Schema(description = "颜色")
        private String color;
    }
}
