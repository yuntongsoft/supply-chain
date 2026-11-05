package com.supplychain.module.supplier.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 供应商履约单 DTO（用于小程序端列表展示）
 *
 * @author supply-chain
 * @since 2026-06-18
 */
@Data
@Schema(description = "供应商履约单")
public class SupplierFulfillmentDTO {

    @Schema(description = "采购单ID")
    private Long id;

    @Schema(description = "采购单号")
    private String orderNo;

    @Schema(description = "创建时间")
    private String createTime;

    @Schema(description = "商品名称")
    private String productName;

    @Schema(description = "状态（value值：0-待确认 1-待配货 2-配货完成 3-已发货 4-门店待收货 5-已完结 6-履约异常）")
    private String status;

    @Schema(description = "门店列表")
    private List<String> stores;

    @Schema(description = "总金额")
    private BigDecimal amount;

    @Schema(description = "门店明细列表")
    private List<StoreDetail> storeDetails;

    /**
     * 门店明细内部类
     */
    @Data
    @Schema(description = "门店明细")
    public static class StoreDetail {
        @Schema(description = "门店ID")
        private Long storeId;

        @Schema(description = "门店名称")
        private String name;

        @Schema(description = "总数量")
        private String quantity;

        @Schema(description = "商品明细列表")
        private List<ProductDetail> products;
    }

    /**
     * 商品明细内部类
     */
    @Data
    @Schema(description = "商品明细")
    public static class ProductDetail {
        @Schema(description = "商品ID")
        private Long productId;

        @Schema(description = "商品名称")
        private String productName;

        @Schema(description = "规格")
        private String specification;

        @Schema(description = "单位")
        private String unit;

        @Schema(description = "数量")
        private String quantity;
    }
}
