package com.supplychain.module.product.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 商品分类简化 DTO（用于列表展示）
 *
 * @author supply-chain
 * @since 2026-06-26
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "商品分类简化信息")
public class ProductCategorySimpleDTO {

    @Schema(description = "分类ID")
    private Long id;

    @Schema(description = "分类名称")
    private String categoryName;
}
