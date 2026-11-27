package com.supplychain.module.wms.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 全盘提交入参
 * 仍有未盘项时须由门店确认按账面保留，避免漏盘被当成盘亏直接冲减库存
 *
 * @author supply-chain
 * @since 2026-11-27
 */
@Data
@Schema(description = "全盘提交入参")
public class WmsStocktakeSubmitVO {

    @Schema(description = "漏盘项是否已确认按账面保留；存在未盘项时必须传 true")
    private Boolean confirmMissed;
}
