package com.supplychain.module.wms.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 出库单审核入参
 *
 * @author supply-chain
 * @since 2026-11-19
 */
@Data
@Schema(description = "出库单审核入参")
public class WmsOutboundAuditDTO {

    @Schema(description = "是否通过，true 时扣减库存并置为已出库")
    private Boolean pass;

    @Schema(description = "审核意见，驳回时必填")
    private String auditRemark;
}
