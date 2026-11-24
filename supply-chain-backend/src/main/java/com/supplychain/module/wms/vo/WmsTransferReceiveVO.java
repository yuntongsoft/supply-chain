package com.supplychain.module.wms.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 调拨收货入参
 *
 * @author supply-chain
 * @since 2026-11-23
 */
@Data
@Schema(description = "调拨收货入参")
public class WmsTransferReceiveVO {

    @Schema(description = "收货备注")
    private String remark;
}
