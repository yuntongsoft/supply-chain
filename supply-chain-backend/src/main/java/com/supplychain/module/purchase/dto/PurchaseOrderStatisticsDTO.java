package com.supplychain.module.purchase.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 采购单统计 DTO
 *
 * @author supply-chain
 * @since 2026-06-12
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "采购单统计")
public class PurchaseOrderStatisticsDTO {

    @Schema(description = "待配货数量")
    private Long pendingPicking;

    @Schema(description = "配货中数量")
    private Long picking;

    @Schema(description = "已发货数量")
    private Long shipped;

    @Schema(description = "待收货数量")
    private Long pendingReceive;

    @Schema(description = "已完结数量")
    private Long completed;

    @Schema(description = "异常数量")
    private Long abnormal;

    @Schema(description = "待审核数量，仅总部直接采购的单据")
    private Long pendingAudit;
}
