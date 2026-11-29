package com.supplychain.module.sales.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 销售退货明细行
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@Data
@Schema(description = "销售退货明细行")
public class SaleReturnItemDTO {

    @Schema(description = "明细ID")
    private Long id;

    @Schema(description = "原销售明细ID，为 null 表示原销售单明细已变更")
    private Long saleItemId;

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

    @Schema(description = "退货数量")
    private BigDecimal qty;

    @Schema(description = "退款单价")
    private BigDecimal refundPrice;

    @Schema(description = "退款金额")
    private BigDecimal refundAmount;

    @Schema(description = "冲减成本单价")
    private BigDecimal costUnit;

    @Schema(description = "冲减成本金额")
    private BigDecimal costAmount;

    @Schema(description = "备注")
    private String remark;
}
