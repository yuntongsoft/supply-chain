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

    @Schema(description = "实际发货数量")
    private BigDecimal shippedQuantity;

    @Schema(description = "单价")
    private BigDecimal unitPrice;

    @Schema(description = "小计金额")
    private BigDecimal subtotal;

    @Schema(description = "明细收货状态：0-待收货 1-已收货 2-部分收货 3-异常")
    private String pickingStatus;

    @Schema(description = "累计实收数量")
    private BigDecimal pickedQuantity;

    @Schema(description = "累计破损数量")
    private BigDecimal damagedQuantity;

    @Schema(description = "最近一次验收结果：0-正常 1-异常")
    private String receivingResult;
}
