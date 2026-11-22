package com.supplychain.module.wms.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 盘点单审核入参
 *
 * @author supply-chain
 * @since 2026-11-21
 */
@Data
@Schema(description = "盘点单审核入参")
public class WmsStocktakeAuditVO {

    @Schema(description = "是否通过，true 时按实时库存生成盘盈盘亏流水并置为已生效")
    private Boolean pass;

    @Schema(description = "审核意见，驳回时必填")
    private String auditRemark;
}
