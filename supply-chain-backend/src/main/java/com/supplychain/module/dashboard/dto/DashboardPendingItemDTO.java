package com.supplychain.module.dashboard.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 首页待处理事项 DTO
 *
 * @author supply-chain
 * @since 2026-06-16
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "首页待处理事项")
public class DashboardPendingItemDTO {

    @Schema(description = "单据类型，与统计卡片 type 同一套取值")
    private String docType;

    @Schema(description = "业务ID")
    private Long businessId;

    @Schema(description = "事项类别，如「要货审核」「出库审核」")
    private String category;

    @Schema(description = "单号")
    private String code;

    @Schema(description = "相关方：门店/供应商/商品")
    private String subject;

    @Schema(description = "状态文案")
    private String status;

    @Schema(description = "紧急程度：urgent/routine")
    private String severity;

    @Schema(description = "为什么现在要处理")
    private String reason;

    @Schema(description = "点进去要做的事")
    private String nextStep;

    @Schema(description = "单据时间")
    private String time;

    @Schema(description = "落点路由")
    private String route;
}
