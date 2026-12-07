package com.supplychain.module.wms.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 商品在某个仓库的最近一次出库时间，用于盘点时识别长期无出库的行
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Data
public class WmsProductLastOutboundDTO {

    private Long productId;

    private LocalDateTime lastOutboundTime;
}
