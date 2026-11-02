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

    @Schema(description = "业务ID（要货单ID/询价单ID/采购单ID）")
    private Long businessId;

    @Schema(description = "业务类型（purchase_request/inquiry_order/purchase_order）")
    private String businessType;

    @Schema(description = "类型")
    private String type;

    @Schema(description = "单号")
    private String code;

    @Schema(description = "内容")
    private String content;

    @Schema(description = "时间")
    private String time;

    @Schema(description = "状态")
    private String status;
}
