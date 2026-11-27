package com.supplychain.module.wms.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 全盘补录入参
 * 门店在盘点中分次保存实盘数量，单据保持盘点中，提交后才进入待审核
 *
 * @author supply-chain
 * @since 2026-11-27
 */
@Data
@Schema(description = "全盘补录入参")
public class WmsStocktakeCountVO {

    @Schema(description = "本次保存的实盘行，按 itemId 更新已有明细，按 productId 追加新商品")
    private List<Line> items;

    /**
     * 单个商品的实盘结果，itemId 与 productId 至少传一个
     */
    @Data
    @Schema(description = "单个商品的实盘结果")
    public static class Line {

        @Schema(description = "明细ID，更新已有明细时传")
        private Long itemId;

        @Schema(description = "商品ID，追加新商品时传")
        private Long productId;

        @Schema(description = "实盘数量，null 表示清除该行实盘（回到未盘）；追加商品时必填且不能为负")
        private BigDecimal actualQty;

        @Schema(description = "备注")
        private String remark;
    }
}
