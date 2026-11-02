package com.supplychain.module.purchase.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 要货单明细 DTO
 *
 * @author supply-chain
 * @since 2026-06-09
 */
@Data
@Schema(description = "要货单明细")
public class PurchaseRequestItemDTO {

    @Schema(description = "明细ID")
    private Long id;

    @Schema(description = "要货单ID")
    private Long requestId;

    @Schema(description = "商品ID")
    private Long productId;

    @Schema(description = "商品名称")
    private String productName;

    @Schema(description = "商品编码")
    private String productCode;

    @Schema(description = "要货数量")
    private BigDecimal quantity;

    @Schema(description = "单位")
    private String unit;

    @Schema(description = "参考单价")
    private BigDecimal referencePrice;

    @Schema(description = "规格")
    private String specification;

    @Schema(description = "预估单价")
    private BigDecimal estimatedPrice;

    @Schema(description = "预估总价")
    private BigDecimal estimatedTotalPrice;

    @Schema(description = "供应商名称")
    private String supplierName;

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "汇总明细ID（关联demand_aggregate_item）")
    private Long aggregateItemId;

    @Schema(description = "询价单明细ID列表（JSON数组，可能参与多个询价）")
    private String inquiryItemIds;

    @Schema(description = "报价明细ID列表（JSON数组，可能有多个供应商报价）")
    private String quoteItemIds;

    @Schema(description = "采购明细ID列表（JSON数组，按时间顺序分配）")
    private String purchaseOrderItemIds;

    @Schema(description = "实际采购数量（从采购明细汇总）")
    private BigDecimal actualPurchaseQuantity;
}
