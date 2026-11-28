package com.supplychain.module.wms.dto;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 成本报表的流水汇总行，按门店 + 商品聚合一个时间区间内的数量与成本
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@Data
public class WmsCostLogAggDTO {

    private Long storeId;

    private Long productId;

    private String productCode;

    private String productName;

    private String unit;

    /** 正向变动合计：采购/期初/盘盈/调拨入库与出库作废回冲 */
    private BigDecimal inboundQty;

    private BigDecimal inboundCost;

    /** 盘盈入库，包含在 inbound 里 */
    private BigDecimal profitQty;

    private BigDecimal profitCost;

    /** 负向变动合计：各类出库与入库作废回滚 */
    private BigDecimal outboundQty;

    private BigDecimal outboundCost;

    /** 报损出库，包含在 outbound 里 */
    private BigDecimal lossQty;

    private BigDecimal lossCost;

    /** 盘亏出库，包含在 outbound 里 */
    private BigDecimal stocktakeLossQty;

    private BigDecimal stocktakeLossCost;
}
