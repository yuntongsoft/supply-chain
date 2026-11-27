package com.supplychain.module.wms.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 盘点单登记入参
 * 管理端与门店端共用；门店端的 storeId 由登录态覆盖，账面数量由后端按库存行取，不接受前端传入
 *
 * @author supply-chain
 * @since 2026-11-21
 */
@Data
@Schema(description = "盘点单登记入参")
public class WmsStocktakeSaveVO {

    @Schema(description = "门店ID，管理端必填；门店端由登录态决定")
    private Long storeId;

    @Schema(description = "盘点类型：0-全盘（按门店仓在库商品自动生成明细，items 忽略）1-抽盘")
    private String stocktakeType;

    @Schema(description = "现场清点日期，格式 yyyy-MM-dd，留空取当天；全盘提交时回写提交日")
    private LocalDate checkDate;

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "盘点明细，抽盘必填；全盘由后端按在库商品生成，无需传入")
    private List<Item> items;

    /**
     * 盘点明细行入参，商品快照与账面数量由后端按商品资料与库存行取值
     */
    @Data
    @Schema(description = "盘点明细行入参")
    public static class Item {

        @Schema(description = "商品ID")
        private Long productId;

        @Schema(description = "实盘数量，需大于等于 0，填 0 表示盘空")
        private BigDecimal actualQty;

        @Schema(description = "备注")
        private String remark;
    }
}
