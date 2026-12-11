package com.supplychain.module.finance.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 结算单审核入参
 *
 * @author supply-chain
 * @since 2026-12-10
 */
@Data
@Schema(description = "结算单审核入参")
public class FinanceBillAuditVO {

    @Schema(description = "是否确认，true 时按明细写往来台账分录")
    private Boolean pass;

    @Size(max = 500, message = "审核意见不能超过 500 个字符")
    @Schema(description = "审核意见，驳回时必填")
    private String auditRemark;
}
