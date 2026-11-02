package com.supplychain.module.supplier.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * 供应商台账汇总 DTO
 *
 * @author supply-chain
 * @since 2026-06-17
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "供应商台账汇总")
public class SupplierLedgerDTO {

    @Schema(description = "总订单数")
    private Integer totalOrders;

    @Schema(description = "已完成订单数")
    private Integer completedOrders;

    @Schema(description = "进行中订单数")
    private Integer pendingOrders;

    @Schema(description = "总销售额")
    private BigDecimal totalSalesAmount;

    @Schema(description = "本月销售额")
    private BigDecimal monthlySalesAmount;
}
