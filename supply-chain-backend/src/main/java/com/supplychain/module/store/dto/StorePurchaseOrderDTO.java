package com.supplychain.module.store.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/**
 * 门店采购单 DTO，向门店端输出采购单概要、供应商信息与履约状态
 *
 * @author supply-chain
 * @since 2026-06-12
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "门店采购单详情")
public class StorePurchaseOrderDTO {

    @Schema(description = "采购单ID")
    private Long id;

    @Schema(description = "采购单号")
    private String orderNo;

    @Schema(description = "供应商ID")
    private Long supplierId;

    @Schema(description = "供应商名称")
    private String supplierName;

    @Schema(description = "状态")
    private String status;

    @Schema(description = "总金额")
    private BigDecimal totalAmount;

    @Schema(description = "商品摘要")
    private String productSummary;

    @Schema(description = "商品数量")
    private Integer itemCount;

    @Schema(description = "创建时间")
    private String createTime;

    @Schema(description = "更新时间")
    private String updateTime;

    @Schema(description = "配货完成时间")
    private String pickTime;

    @Schema(description = "本门店发货时间")
    private String shipTime;

    @Schema(description = "本门店收货时间")
    private String receiveTime;

    @Schema(description = "配送模式（0-直配 1-集采集配）")
    private Integer deliveryMode;

    @Schema(description = "物流单号")
    private String logisticsNo;

    @Schema(description = "物流公司")
    private String logisticsCompany;

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "商品明细")
    private List<ItemDTO> items;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "商品明细")
    public static class ItemDTO {
        @Schema(description = "商品ID")
        private Long productId;

        @Schema(description = "商品名称")
        private String productName;

        @Schema(description = "商品编码")
        private String productCode;

        @Schema(description = "规格")
        private String specification;

        @Schema(description = "单位")
        private String unit;

        @Schema(description = "数量")
        private BigDecimal quantity;

        @Schema(description = "单价")
        private BigDecimal unitPrice;

        @Schema(description = "小计")
        private BigDecimal subtotal;

        @Schema(description = "配货状态")
        private String pickingStatus;
    }
}
