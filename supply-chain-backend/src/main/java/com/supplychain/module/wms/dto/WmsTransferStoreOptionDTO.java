package com.supplychain.module.wms.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 门店端可选的调入门店
 *
 * @author supply-chain
 * @since 2026-11-23
 */
@Data
@Schema(description = "可调入门店")
public class WmsTransferStoreOptionDTO {

    @Schema(description = "门店ID")
    private Long storeId;

    @Schema(description = "门店名称")
    private String storeName;
}
