package com.supplychain.module.sales.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * 毛利报表：只汇总已作废单据之外的销售额与退货额，再减去对应成本快照
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@Data
@Schema(description = "毛利报表")
public class SaleMarginReportDTO {

    @Schema(description = "明细行，按门店与商品编码排序")
    private List<SaleMarginRowDTO> rows = new ArrayList<>();

    @Schema(description = "期间销售额（折后）")
    private BigDecimal salesAmount;

    @Schema(description = "期间退款金额")
    private BigDecimal refundAmount;

    @Schema(description = "净销售额 = 销售额 − 退款")
    private BigDecimal netSalesAmount;

    @Schema(description = "销售成本（出库时点快照合计）")
    private BigDecimal costAmount;

    @Schema(description = "退货冲减成本")
    private BigDecimal refundCostAmount;

    @Schema(description = "净销售成本 = 销售成本 − 退货成本")
    private BigDecimal netCostAmount;

    @Schema(description = "毛利 = 净销售额 − 净销售成本")
    private BigDecimal grossProfit;

    @Schema(description = "毛利率(%) = 毛利 ÷ 净销售额 × 100，净销售额不大于 0 时为空")
    private BigDecimal grossRate;
}
