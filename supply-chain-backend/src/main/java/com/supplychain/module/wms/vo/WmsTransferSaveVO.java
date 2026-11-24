package com.supplychain.module.wms.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 调拨单登记入参
 * 管理端与门店端共用；门店端的调出门店由登录态覆盖，账面数量由后端按库存行取，不接受前端传入
 *
 * @author supply-chain
 * @since 2026-11-23
 */
@Data
@Schema(description = "调拨单登记入参")
public class WmsTransferSaveVO {

    @Schema(description = "调出门店ID，管理端必填；门店端由登录态决定")
    private Long fromStoreId;

    @Schema(description = "调入门店ID，必填且不能与调出门店相同")
    private Long toStoreId;

    @Schema(description = "调拨类型：0-门店配送 2-调拨出库，字典 wms_transfer_type")
    private String transferType;

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "调拨明细")
    private List<Item> items;

    /**
     * 调拨明细行入参，商品快照、账面快照与单价由后端取值
     */
    @Data
    @Schema(description = "调拨明细行入参")
    public static class Item {

        @Schema(description = "商品ID")
        private Long productId;

        @Schema(description = "调拨数量，需大于 0")
        private BigDecimal transferQty;

        @Schema(description = "备注")
        private String remark;
    }
}
