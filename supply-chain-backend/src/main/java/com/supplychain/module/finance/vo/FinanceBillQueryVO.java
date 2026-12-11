package com.supplychain.module.finance.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/**
 * 结算单查询参数
 *
 * @author supply-chain
 * @since 2026-12-10
 */
@Data
@Schema(description = "结算单查询参数")
public class FinanceBillQueryVO {

    @Schema(description = "结算类型：1-发票登记 2-付款登记，留空查两类")
    private String billType;

    @Schema(description = "供应商ID")
    private Long supplierId;

    @Schema(description = "状态：0-待审核 1-已确认 2-已驳回 3-已作废")
    private String status;

    @Schema(description = "关键字，按结算单号或发票号码模糊匹配")
    private String keyword;

    @Schema(description = "票据日期起（含），格式 yyyy-MM-dd")
    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private LocalDate startDate;

    @Schema(description = "票据日期止（含），格式 yyyy-MM-dd")
    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private LocalDate endDate;
}
