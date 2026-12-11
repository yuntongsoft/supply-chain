package com.supplychain.module.finance.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/**
 * 供应商对账单查询参数
 *
 * @author supply-chain
 * @since 2026-12-10
 */
@Data
@Schema(description = "供应商对账单查询参数")
public class PayableStatementQueryVO {

    @Schema(description = "供应商ID，必填")
    private Long supplierId;

    @Schema(description = "对账期间起（含），留空取本月 1 号")
    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private LocalDate startDate;

    @Schema(description = "对账期间止（含），留空取今天")
    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private LocalDate endDate;
}
