package com.supplychain.module.sales.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 毛利明细行：同一门店同一商品汇总销售与退货
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@Data
@Schema(description = "毛利明细行")
public class SaleMarginRowDTO {

    @Schema(description = "门店ID")
    private Long storeId;

    @Schema(description = "门店名称")
    private String storeName;

    @Schema(description = "商品ID")
    private Long productId;

    @Schema(description = "商品编码")
    private String productCode;

    @Schema(description = "商品名称")
    private String productName;

    @Schema(description = "规格")
    private String specification;

    @Schema(description = "计量单位")
    private String unit;

    @Schema(description = "销售数量")
    private BigDecimal saleQty;

    @Schema(description = "销售额（折后）")
    private BigDecimal salesAmount;

    @Schema(description = "退货数量")
    private BigDecimal refundQty;

    @Schema(description = "退款金额")
    private BigDecimal refundAmount;

    @Schema(description = "净销售额 = 销售额 − 退款")
    private BigDecimal netSalesAmount;

    @Schema(description = "销售成本")
    private BigDecimal costAmount;

    @Schema(description = "退货冲减成本")
    private BigDecimal refundCostAmount;

    @Schema(description = "净销售成本 = 销售成本 − 退货成本")
    private BigDecimal netCostAmount;

    @Schema(description = "毛利 = 净销售额 − 净销售成本")
    private BigDecimal grossProfit;

    @Schema(description = "毛利率(%)，净销售额不大于 0 时为空")
    private BigDecimal grossRate;
}
