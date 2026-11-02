package com.supplychain.module.product.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * 商品简化 DTO（用于列表展示）
 *
 * @author supply-chain
 * @since 2026-06-26
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "商品简化信息")
public class ProductSimpleDTO {

    @Schema(description = "商品ID")
    private Long id;

    @Schema(description = "商品名称")
    private String productName;

    @Schema(description = "商品编码")
    private String productCode;

    @Schema(description = "规格")
    private String specification;

    @Schema(description = "单位")
    private String unit;

    @Schema(description = "参考单价")
    private BigDecimal referencePrice;

    @Schema(description = "分类ID")
    private Long categoryId;
}
