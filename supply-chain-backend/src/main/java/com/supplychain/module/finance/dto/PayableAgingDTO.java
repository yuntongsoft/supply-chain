package com.supplychain.module.finance.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 应付账龄分布：把各供应商摊派后的未清余额按到期日合并，供台账页顶部卡片一次读全
 *
 * @author supply-chain
 * @since 2026-12-10
 */
@Data
@Schema(description = "应付账龄分布")
public class PayableAgingDTO {

    @Schema(description = "有未付余额的供应商数")
    private Integer supplierCount;

    @Schema(description = "未付余额合计")
    private BigDecimal unpaidAmount;

    @Schema(description = "未到期金额")
    private BigDecimal notDueAmount;

    @Schema(description = "逾期 1-30 天")
    private BigDecimal overdue30Amount;

    @Schema(description = "逾期 31-60 天")
    private BigDecimal overdue60Amount;

    @Schema(description = "逾期 61-90 天")
    private BigDecimal overdue90Amount;

    @Schema(description = "逾期 90 天以上")
    private BigDecimal overdue90PlusAmount;

    @Schema(description = "逾期合计")
    private BigDecimal overdueAmount;

    @Schema(description = "超付/预付合计：付款超出全部未清收货行的部分，未付 = 五个桶之和 − 本列")
    private BigDecimal overpaidAmount;

    @Schema(description = "最早逾期未清到期日，无逾期余额时为空；供应商列表的「最早到期日」含未到期行，两者不同口径")
    private LocalDate earliestDueDate;
}
