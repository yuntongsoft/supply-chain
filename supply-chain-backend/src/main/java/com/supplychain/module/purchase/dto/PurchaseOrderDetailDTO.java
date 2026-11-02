package com.supplychain.module.purchase.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/**
 * 采购单详情 DTO（供应商端）
 *
 * @author supply-chain
 * @since 2026-06-15
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "采购单详情")
public class PurchaseOrderDetailDTO {

    @Schema(description = "采购单ID")
    private Long id;

    @Schema(description = "采购单号")
    private String orderNo;

    @Schema(description = "状态")
    private String status;

    @Schema(description = "总金额")
    private BigDecimal totalAmount;

    @Schema(description = "创建时间")
    private String createTime;

    @Schema(description = "门店配送列表（按门店分组）")
    private List<StoreShipmentDTO> storeShipments;

    @Schema(description = "报价单配送方式（继承自报价，不可修改）")
    private String quoteDeliveryMode;

    @Schema(description = "配送模式（0-直配，1-集采集配）")
    private String deliveryMode;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "门店配送信息")
    public static class StoreShipmentDTO {
        @Schema(description = "门店ID")
        private Long storeId;

        @Schema(description = "门店名称")
        private String storeName;

        @Schema(description = "门店地址")
        private String storeAddress;

        @Schema(description = "该门店的商品明细")
        private List<StoreProductDTO> products;

        @Schema(description = "该门店配送状态（0-待发货，1-已发货）")
        private Integer shipStatus;

        @Schema(description = "物流单号（已发货时）")
        private String trackingNo;

        @Schema(description = "物流公司（已发货时）")
        private String logisticsCompany;

        @Schema(description = "配送方式（继承自报价单：EXPRESS-快递配送, LOGISTICS-物流配送, SELF_PICKUP-自提, DOOR_TO_DOOR-送货上门）")
        private String deliveryType;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "门店商品明细")
    public static class StoreProductDTO {
        @Schema(description = "明细ID")
        private Long itemId;

        @Schema(description = "商品ID")
        private Long productId;

        @Schema(description = "商品名称")
        private String productName;

        @Schema(description = "规格")
        private String specification;

        @Schema(description = "单位")
        private String unit;

        @Schema(description = "要货数量")
        private BigDecimal quantity;

        @Schema(description = "单价")
        private BigDecimal price;

        @Schema(description = "小计")
        private BigDecimal subtotal;

        @Schema(description = "配货状态（0-未配货，1-已配货）")
        private String pickingStatus;

        @Schema(description = "实际配货数量")
        private BigDecimal pickedQuantity;

        @Schema(description = "实际发货数量")
        private BigDecimal actualShippedQuantity;
    }
}
