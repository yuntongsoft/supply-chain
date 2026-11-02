package com.supplychain.module.store.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * 门店统计信息 DTO
 *
 * @author supply-chain
 * @since 2026-06-08
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "门店统计信息")
public class StoreStatisticsDTO {

    @Schema(description = "要货单总数")
    private Integer totalRequests;

    @Schema(description = "待审核要货单数")
    private Integer pendingRequests;

    @Schema(description = "采购单总数")
    private Integer totalOrders;

    @Schema(description = "待收货采购单数")
    private Integer pendingOrders;

    @Schema(description = "本月采购金额")
    private BigDecimal monthlyPurchaseAmount;

    @Schema(description = "累计采购金额")
    private BigDecimal totalPurchaseAmount;

    @Schema(description = "收货次数")
    private Integer totalReceived;

    @Schema(description = "账号数量")
    private Integer accountCount;
}
