package com.supplychain.module.store.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 门店端采购订单统计 DTO
 *
 * @author supply-chain
 * @since 2026-06-10
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "门店端采购订单统计")
public class StorePurchaseOrderStatisticsDTO {

    @Schema(description = "进行中数量（待确认、配货中、已发货、待收货）")
    private Long inProgress;

    @Schema(description = "进行中百分比")
    private Integer inProgressPercent;

    @Schema(description = "已完成数量")
    private Long completed;

    @Schema(description = "已完成百分比")
    private Integer completedPercent;

    @Schema(description = "异常数量")
    private Long exception;

    @Schema(description = "异常百分比")
    private Integer exceptionPercent;

    @Schema(description = "总数")
    private Long total;
}
