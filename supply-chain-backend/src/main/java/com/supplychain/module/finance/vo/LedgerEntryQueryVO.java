package com.supplychain.module.finance.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/**
 * 往来流水查询参数
 *
 * @author supply-chain
 * @since 2026-12-10
 */
@Data
@Schema(description = "往来流水查询参数")
public class LedgerEntryQueryVO {

    @Schema(description = "供应商ID，留空查全部供应商")
    private Long supplierId;

    @Schema(description = "分录类型：1-下单承诺 2-收货应付 3-退供冲减 4-折让赔款 5-发票 6-付款 7-10-各类作废反向行，留空查全部")
    private String entryType;

    @Schema(description = "采购单ID，从对账单或采购单下钻时带上")
    private Long orderId;

    @Schema(description = "关键字，按来源单号、供应商名称或备注模糊匹配")
    private String keyword;

    @Schema(description = "业务日期起（含），归期只看 biz_date")
    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private LocalDate startDate;

    @Schema(description = "业务日期止（含）")
    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private LocalDate endDate;
}
