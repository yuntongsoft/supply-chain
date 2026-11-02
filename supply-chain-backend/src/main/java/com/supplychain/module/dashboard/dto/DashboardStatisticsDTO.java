package com.supplychain.module.dashboard.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * 首页统计数据 DTO
 *
 * @author supply-chain
 * @since 2026-06-15
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "首页统计数据")
public class DashboardStatisticsDTO {

    @Schema(description = "门店总数")
    private Integer storeCount;

    @Schema(description = "供应商总数")
    private Integer supplierCount;

    @Schema(description = "商品总数")
    private Integer productCount;

    @Schema(description = "待审核要货单数")
    private Integer pendingRequestCount;

    @Schema(description = "进行中询价单数")
    private Integer ongoingInquiryCount;

    @Schema(description = "待发货采购单数")
    private Integer pendingShipmentCount;

    @Schema(description = "本月采购金额")
    private BigDecimal monthlyPurchaseAmount;

    @Schema(description = "累计采购金额")
    private BigDecimal totalPurchaseAmount;

    @Schema(description = "今日新增要货单数")
    private Integer todayNewRequests;

    @Schema(description = "今日完成采购单数")
    private Integer todayCompletedOrders;
}
