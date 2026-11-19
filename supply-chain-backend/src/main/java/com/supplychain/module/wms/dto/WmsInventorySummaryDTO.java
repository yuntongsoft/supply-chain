package com.supplychain.module.wms.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 门店库存汇总
 *
 * @author supply-chain
 * @since 2026-11-18
 */
@Data
@Schema(description = "门店库存汇总")
public class WmsInventorySummaryDTO {

    @Schema(description = "在库商品种类数，按库存行计数")
    private Integer productCount;
}
