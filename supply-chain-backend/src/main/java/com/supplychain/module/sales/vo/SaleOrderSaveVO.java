package com.supplychain.module.sales.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 销售单登记入参
 * 管理端与门店端共用；门店端的 storeId 由登录态覆盖，不接受前端传入
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@Data
@Schema(description = "销售单登记入参")
public class SaleOrderSaveVO {

    @Schema(description = "门店ID，管理端必填；门店端由登录态决定")
    private Long storeId;

    @Schema(description = "销售业务时间，留空取当前时间；补录过往交易时按实际成交时间填写")
    private LocalDateTime saleTime;

    @Schema(description = "整单折扣，按行净额比例摊到明细，余数按小数部分补齐")
    private BigDecimal discountAmount;

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "销售明细")
    private List<Item> items;

    /**
     * 销售明细行入参，商品编码/名称/规格/单位由后端按商品资料快照
     */
    @Data
    @Schema(description = "销售明细行入参")
    public static class Item {

        @Schema(description = "商品ID")
        private Long productId;

        @Schema(description = "销售数量，需大于 0")
        private BigDecimal qty;

        @Schema(description = "成交单价，留空取商品参考价")
        private BigDecimal salePrice;

        @Schema(description = "行折扣，不可超过行折前金额")
        private BigDecimal discountAmount;

        @Schema(description = "备注")
        private String remark;
    }
}
