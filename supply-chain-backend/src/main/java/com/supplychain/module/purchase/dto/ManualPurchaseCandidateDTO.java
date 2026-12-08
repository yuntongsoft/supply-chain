package com.supplychain.module.purchase.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;

/**
 * 直接采购候选商品行 DTO：一张已审核要货单里该供应商可供、且仍有未采购需求的汇总明细
 *
 * @author supply-chain
 * @since 2026-12-08
 */
@Data
@Schema(description = "直接采购候选商品行")
public class ManualPurchaseCandidateDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(description = "需求汇总明细ID")
    private Long aggItemId;

    @Schema(description = "要货单ID")
    private Long requestId;

    @Schema(description = "要货单号")
    private String requestNo;

    @Schema(description = "门店ID")
    private Long storeId;

    @Schema(description = "门店名称")
    private String storeName;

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

    @Schema(description = "需求总量")
    private BigDecimal totalQuantity;

    @Schema(description = "已被直接采购占用量（含待审核单据）")
    private BigDecimal purchasedQuantity;

    @Schema(description = "剩余可采购量")
    private BigDecimal remainingQuantity;

    @Schema(description = "本单已占量，仅编辑回显时返回")
    private BigDecimal orderedQuantity;

    @Schema(description = "本单已占行保存的采购单价，仅编辑回显时返回")
    private BigDecimal orderedPrice;

    @Schema(description = "该供应商的供货价，作为采购单价默认值")
    private BigDecimal supplyPrice;

    @Schema(description = "供应商类型：0-主供 1-备选")
    private Integer supplierType;
}
