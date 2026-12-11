package com.supplychain.module.finance.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 供应商对账单：上半是期间流量，下半是按采购单的差额明细
 * 流量列（期初/本期发生/本期开票/本期付款/期末）按业务日期切片，
 * 明细行与未开票/未付差额一律取截至期末的全量口径，两者不能混算
 *
 * @author supply-chain
 * @since 2026-12-10
 */
@Data
@Schema(description = "供应商对账单")
public class PayableStatementDTO {

    @Schema(description = "供应商ID")
    private Long supplierId;

    @Schema(description = "供应商名称")
    private String supplierName;

    @Schema(description = "对账期间起")
    private LocalDate startDate;

    @Schema(description = "对账期间止")
    private LocalDate endDate;

    @Schema(description = "期初未付：期间起之前全部业务日期的应付发生额 − 已付款额")
    private BigDecimal openingUnpaidAmount;

    @Schema(description = "本期应付发生额")
    private BigDecimal periodPayableAmount;

    @Schema(description = "本期开票额")
    private BigDecimal periodInvoicedAmount;

    @Schema(description = "本期付款额")
    private BigDecimal periodPaidAmount;

    @Schema(description = "期末未付 = 期初未付 + 本期发生 − 本期付款")
    private BigDecimal closingUnpaidAmount;

    @Schema(description = "期末未开票 = 全量应付发生额 − 全量已开票额")
    private BigDecimal closingUninvoicedAmount;

    @Schema(description = "全量下单承诺额，与应付发生额的差额即已下单未收货部分")
    private BigDecimal commitAmount;

    @Schema(description = "全量应付发生额")
    private BigDecimal payableAmount;

    @Schema(description = "全量已开票额")
    private BigDecimal invoicedAmount;

    @Schema(description = "全量已付款额")
    private BigDecimal paidAmount;

    @Schema(description = "开票超出已发生额的采购单数，0 表示三单口径自洽")
    private Integer invoiceExceededCount;

    @Schema(description = "超付的采购单数")
    private Integer overpaidCount;

    @Schema(description = "按采购单的对账明细")
    private List<StatementOrderLineDTO> lines;
}
