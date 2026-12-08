package com.supplychain.module.purchase.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 采购单审核入参：通过才进入履约，驳回必须说明原因
 *
 * @author supply-chain
 * @since 2026-12-08
 */
@Data
@Schema(description = "采购单审核入参")
public class PurchaseOrderAuditVO {

    @Schema(description = "是否通过，true 时生成履约记录并通知供应商")
    private Boolean pass;

    @Size(max = 500, message = "审核意见不能超过500个字符")
    @Schema(description = "审核意见，驳回时必填")
    private String auditRemark;
}
