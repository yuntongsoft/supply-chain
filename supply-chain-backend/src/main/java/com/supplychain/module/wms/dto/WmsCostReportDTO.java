package com.supplychain.module.wms.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * 成本报表：按门店与商品汇总的当前库存成本与期间成本流水。
 * 数量单位不统一，合计只给金额；期间口径按流水操作时间筛选。
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@Data
@Schema(description = "库存成本报表")
public class WmsCostReportDTO {

    @Schema(description = "成本明细行，按门店与商品编码排序")
    private List<WmsCostItemDTO> items = new ArrayList<>();

    @Schema(description = "当前库存金额合计")
    private BigDecimal stockAmount;

    @Schema(description = "期间入库成本合计")
    private BigDecimal inboundCost;

    @Schema(description = "期间出库成本合计")
    private BigDecimal outboundCost;

    @Schema(description = "期间报损成本合计（损耗金额）")
    private BigDecimal lossCost;

    @Schema(description = "期间盘亏成本合计")
    private BigDecimal stocktakeLossCost;

    @Schema(description = "期间盘盈成本合计")
    private BigDecimal profitCost;
}
