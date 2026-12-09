package com.supplychain.module.dashboard.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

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

    @Schema(description = "所属分组：purchase/wms/sales")
    private String group;

    @Schema(description = "卡片标识，前端据此取图标")
    private String type;

    @Schema(description = "标签")
    private String label;

    @Schema(description = "数值，取数失败或比率算不出时为空")
    private BigDecimal value;

    @Schema(description = "展示格式：count/money/percent")
    private String format;

    @Schema(description = "颜色")
    private String color;

    @Schema(description = "底部口径说明")
    private String footer;

    @Schema(description = "下钻路由，指向对应列表页的同一筛选")
    private String route;
}
