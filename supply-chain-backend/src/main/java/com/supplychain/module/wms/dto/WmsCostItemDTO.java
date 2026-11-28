package com.supplychain.module.wms.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 成本报表行：一个门店仓商品的当前库存成本与期间成本流水
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@Data
@Schema(description = "门店商品成本行")
public class WmsCostItemDTO {

    @Schema(description = "门店ID")
    private Long storeId;

    @Schema(description = "门店名称")
    private String storeName;

    @Schema(description = "商品ID")
    private Long productId;

    @Schema(description = "商品编码")
    private String productCode;

    @Schema(description = "商品名称")
    private String productName;

    @Schema(description = "计量单位，字典 product_unit")
    private String unit;

    @Schema(description = "当前单位成本（移动加权平均）")
    private BigDecimal unitCost;

    @Schema(description = "当前库存数量")
    private BigDecimal quantity;

    @Schema(description = "当前库存金额 = 库存数量 × 单位成本")
    private BigDecimal amount;

    @Schema(description = "期间入库数量，含盘盈与出库作废回冲")
    private BigDecimal inboundQty;

    @Schema(description = "期间入库成本金额")
    private BigDecimal inboundCost;

    @Schema(description = "期间出库数量，含报损、盘亏与入库作废回滚")
    private BigDecimal outboundQty;

    @Schema(description = "期间出库成本金额")
    private BigDecimal outboundCost;

    @Schema(description = "期间报损数量")
    private BigDecimal lossQty;

    @Schema(description = "期间报损成本金额，即损耗金额")
    private BigDecimal lossCost;

    @Schema(description = "期间盘亏数量")
    private BigDecimal stocktakeLossQty;

    @Schema(description = "期间盘亏成本金额")
    private BigDecimal stocktakeLossCost;

    @Schema(description = "期间盘盈数量")
    private BigDecimal profitQty;

    @Schema(description = "期间盘盈成本金额")
    private BigDecimal profitCost;
}
