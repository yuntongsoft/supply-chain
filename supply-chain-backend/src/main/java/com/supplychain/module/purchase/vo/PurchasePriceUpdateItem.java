package com.supplychain.module.purchase.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;

/**
 * 下单时同步的报价明细采购价
 *
 * @author supply-chain
 * @since 2026-11-05
 */
@Data
@Schema(description = "下单时同步的报价明细采购价")
public class PurchasePriceUpdateItem implements Serializable {

    private static final long serialVersionUID = 1L;

    @NotNull(message = "报价明细ID不能为空")
    @Schema(description = "报价明细ID", required = true)
    private Long quoteItemId;

    @NotNull(message = "采购价不能为空")
    @DecimalMin(value = "0.01", message = "采购价必须大于0")
    @Schema(description = "采购单价（协商后价格）", required = true)
    private BigDecimal purchasePrice;
}
