package com.supplychain.module.purchase.dto;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 本店该品的可用库存与未完结在途：可用量沿用 quantity − locked_qty，
 * 在途按采购明细逐行「下单量 − 累计实收」再汇总，与补货建议同一口径
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Data
public class ApprovalStockRowDTO {

    private Long storeId;

    private Long productId;

    private BigDecimal availableQty;

    private BigDecimal inboundQty;
}
