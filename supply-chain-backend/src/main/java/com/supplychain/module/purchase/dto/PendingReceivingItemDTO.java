package com.supplychain.module.purchase.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 待收货商品明细 DTO
 *
 * @author supply-chain
 * @since 2026-06-09
 */
@Data
@Schema(description = "待收货商品明细")
public class PendingReceivingItemDTO {

    @Schema(description = "明细ID")
    private Long id;

    @Schema(description = "商品ID")
    private Long productId;

    @Schema(description = "商品名称")
    private String productName;

    @Schema(description = "商品编码")
    private String productCode;

    @Schema(description = "规格")
    private String specification;

    @Schema(description = "单位")
    private String unit;

    @Schema(description = "约定数量")
    private BigDecimal quantity;

    @Schema(description = "单价")
    private BigDecimal unitPrice;

    @Schema(description = "小计金额")
    private BigDecimal subtotal;
}
