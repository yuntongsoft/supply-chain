package com.supplychain.module.purchase.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 采购单简单信息 DTO（用于列表展示）
 *
 * @author supply-chain
 * @since 2026-06-08
 */
@Data
@Schema(description = "采购单简单信息")
public class PurchaseOrderSimpleDTO {

    @Schema(description = "采购单ID")
    private Long id;

    @Schema(description = "采购单号")
    private String orderNo;

    @Schema(description = "门店名称")
    private String storeName;

    @Schema(description = "供应商名称")
    private String supplierName;

    @Schema(description = "状态")
    private String status;

    @Schema(description = "总金额")
    private BigDecimal totalAmount;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "发货时间")
    private LocalDateTime shipTime;

    @Schema(description = "物流单号")
    private String trackingNo;
}
