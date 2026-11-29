package com.supplychain.module.sales.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 毛利报表聚合行：销售与退货在 Service 层按门店 + 商品合并
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@Data
@Schema(description = "毛利报表聚合行")
public class SaleMarginAggDTO {

    @Schema(description = "门店ID")
    private Long storeId;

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

    @Schema(description = "数量合计")
    private BigDecimal qty;

    @Schema(description = "金额合计：销售为净销售额，退货为退款金额")
    private BigDecimal amount;

    @Schema(description = "成本合计：销售为出库成本，退货为冲减成本")
    private BigDecimal costAmount;
}
