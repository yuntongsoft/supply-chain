package com.supplychain.module.store.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 门店要货单明细项 DTO
 *
 * @author supply-chain
 * @since 2026-06-08
 */
@Data
@Schema(description = "门店要货单明细项")
public class StorePurchaseRequestItemDTO {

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

    @Schema(description = "规格")
    private String specification;

    @Schema(description = "单位")
    private String unit;

    @Schema(description = "数量")
    private BigDecimal quantity;

    @Schema(description = "供应商名称")
    private String supplierName;

    @Schema(description = "备注")
    private String remark;
}
