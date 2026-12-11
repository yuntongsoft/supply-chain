package com.supplychain.module.finance.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 对账单行：一张采购单的四个投影差额，三单匹配落在行级
 * 未挂采购单的结算（整单核销、折让赔款）单独成行，orderId 为空
 *
 * @author supply-chain
 * @since 2026-12-10
 */
@Data
@Schema(description = "供应商对账单行（按采购单）")
public class StatementOrderLineDTO {

    @Schema(description = "采购单ID，未挂单的行为空")
    private Long orderId;

    @Schema(description = "采购单号，未挂单的行为「未挂采购单」")
    private String orderNo;

    @Schema(description = "该单最早业务日期，用于说明这一行的发生时间跨度起点")
    private LocalDate firstBizDate;

    @Schema(description = "该单最晚业务日期")
    private LocalDate lastBizDate;

    @Schema(description = "对账期间内的分录条数，0 表示本期无动销、只是还挂着余额")
    private Integer periodEntryCount;

    @Schema(description = "下单承诺合计")
    private BigDecimal commitAmount;

    @Schema(description = "应付发生额合计（收货 − 退供 − 折让）")
    private BigDecimal payableAmount;

    @Schema(description = "已开票额合计")
    private BigDecimal invoicedAmount;

    @Schema(description = "已付款额合计")
    private BigDecimal paidAmount;

    @Schema(description = "未开票差额 = 应付发生额 − 已开票额，负数说明开票超出已发生额")
    private BigDecimal uninvoicedAmount;

    @Schema(description = "未付差额 = 应付发生额 − 已付款额，负数说明超付")
    private BigDecimal unpaidAmount;

    @Schema(description = "该单最早的收货到期日，不扣付款，无收货行时为空")
    private LocalDate earliestDueDate;
}
