package com.supplychain.module.finance.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 供应商应付汇总：四个投影各是一个合计，没有哪一列单独等于「欠多少」
 * 金额列由 SQL 按分录类型分桶求和，账龄列由付款先进先出摊派后回填
 *
 * @author supply-chain
 * @since 2026-12-10
 */
@Data
@Schema(description = "供应商应付汇总")
public class SupplierPayableDTO {

    @Schema(description = "供应商ID，即台账行的往来单位ID")
    private Long supplierId;

    @Schema(description = "供应商名称快照")
    private String supplierName;

    @Schema(description = "下单承诺：Σ(1 + 7)，未收货的单子也在这里，不进应付")
    private BigDecimal commitAmount;

    @Schema(description = "应付发生额：Σ(2 + 3 + 4 + 8 + 9)，收货建立、退供与折让冲减")
    private BigDecimal payableAmount;

    @Schema(description = "已开票额：Σ(5) 与其反向行，反向行按被冲销原行的分录类型归位")
    private BigDecimal invoicedAmount;

    @Schema(description = "已付款额：Σ(6) 与其反向行")
    private BigDecimal paidAmount;

    @Schema(description = "未开票 = 应付发生额 − 已开票额，负数表示开票超出已发生额")
    private BigDecimal uninvoicedAmount;

    @Schema(description = "未付款 = 应付发生额 − 已付款额，负数表示超付")
    private BigDecimal unpaidAmount;

    @Schema(description = "未到期余额：付款摊派后剩余收货行的到期日晚于今天")
    private BigDecimal notDueAmount;

    @Schema(description = "逾期 1-30 天余额，按收货行到期日计")
    private BigDecimal overdue30Amount;

    @Schema(description = "逾期 31-60 天余额")
    private BigDecimal overdue60Amount;

    @Schema(description = "逾期 61-90 天余额")
    private BigDecimal overdue90Amount;

    @Schema(description = "逾期 90 天以上余额")
    private BigDecimal overdue90PlusAmount;

    @Schema(description = "逾期合计 = 四个逾期桶之和")
    private BigDecimal overdueAmount;

    @Schema(description = "超付/预付：付款与冲减超出全部未清收货行的部分。未付 = 五个账龄桶之和 − 本列")
    private BigDecimal overpaidAmount;

    @Schema(description = "最早未清到期日，账龄最久那条收货行的到期日")
    private LocalDate earliestDueDate;

    @Schema(description = "最早未清业务日期，货到未结最久那条收货行的业务日")
    private LocalDate earliestBizDate;

    @Schema(description = "结算账期（天），供应商当前值，仅作解释；历史行的到期日是写入时快照")
    private Integer paymentTermDays;
}
