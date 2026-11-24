package com.supplychain.module.wms.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 调拨单审核入参
 *
 * @author supply-chain
 * @since 2026-11-23
 */
@Data
@Schema(description = "调拨单审核入参")
public class WmsTransferAuditVO {

    @Schema(description = "是否通过，true 时调出扣减、调入在途入账并生成出库/入库单")
    private Boolean pass;

    @Schema(description = "审核意见，驳回时必填")
    private String auditRemark;
}
