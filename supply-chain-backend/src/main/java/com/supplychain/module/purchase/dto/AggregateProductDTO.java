package com.supplychain.module.purchase.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;

/**
 * 需求汇总商品统计 DTO
 *
 * @author supply-chain
 * @since 2026-06-10
 */
@Data
@Schema(description = "需求汇总商品统计")
public class AggregateProductDTO implements Serializable {

    private static final long serialVersionUID = 1L;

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

    @Schema(description = "总数量")
    private BigDecimal totalQuantity;

    @Schema(description = "已直接采购数量（含待审核单据占用）")
    private BigDecimal purchasedQuantity;

    @Schema(description = "剩余需求 = 总数量 − 已直接采购数量")
    private BigDecimal remainingQuantity;

    @Schema(description = "门店数")
    private Integer storeCount;

    @Schema(description = "询价状态：0-待询价 1-已询价 2-已完成")
    private Integer inquiryStatus;

    @Schema(description = "询价状态名称")
    private String inquiryStatusName;

    @Schema(description = "关联的汇总ID（取最小值）")
    private Long aggregateId;
}
