package com.supplychain.module.sales.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 销售明细行
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@Data
@Schema(description = "销售明细行")
public class SaleOrderItemDTO {

    @Schema(description = "明细ID")
    private Long id;

    @Schema(description = "商品ID")
    private Long productId;

    @Schema(description = "商品编码")
    private String productCode;

    @Schema(description = "商品名称")
    private String productName;

    @Schema(description = "规格")
    private String specification;

    @Schema(description = "计量单位")
    private String unit;

    @Schema(description = "销售数量")
    private BigDecimal qty;

    @Schema(description = "成交单价（折前）")
    private BigDecimal salePrice;

    @Schema(description = "折前金额")
    private BigDecimal grossAmount;

    @Schema(description = "行折扣，含整单折扣摊销")
    private BigDecimal discountAmount;

    @Schema(description = "行净销售额")
    private BigDecimal netAmount;

    @Schema(description = "销售成本单价，出库时点移动加权均价快照")
    private BigDecimal costUnit;

    @Schema(description = "销售成本金额")
    private BigDecimal costAmount;

    @Schema(description = "已退数量，详情接口回填")
    private BigDecimal returnedQty;

    @Schema(description = "备注")
    private String remark;
}
