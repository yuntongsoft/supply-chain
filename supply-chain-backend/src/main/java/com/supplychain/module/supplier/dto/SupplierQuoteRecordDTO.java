package com.supplychain.module.supplier.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * 供应商报价记录 DTO，用于供应商端查询历史报价明细
 *
 * @author supply-chain
 * @since 2026-06-10
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "供应商报价记录（报价明细级别）")
public class SupplierQuoteRecordDTO {

    @Schema(description = "报价明细ID")
    private Long id;

    @Schema(description = "询价单号")
    private String inquiryNo;

    @Schema(description = "商品名称")
    private String productName;

    @Schema(description = "商品编码")
    private String productCode;

    @Schema(description = "报价单价")
    private BigDecimal unitPrice;

    @Schema(description = "报价数量")
    private BigDecimal quantity;

    @Schema(description = "报价小计")
    private BigDecimal subtotal;

    @Schema(description = "报价时间")
    private String submitTime;

    @Schema(description = "报价明细状态：0-待评标 1-已中标 2-未中标")
    private String status;
}
