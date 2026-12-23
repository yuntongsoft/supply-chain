package com.supplychain.module.wms.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 调拨明细行
 * 审核时跨批次调拨会在同一单下拆成多行，每行对应一个实际搬运的批次
 *
 * @author LiuShengDong
 * @since 2026-11-23
 */
@Data
@Schema(description = "调拨明细行")
public class WmsTransferItemDTO {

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

    @Schema(description = "计量单位，字典 product_unit")
    private String unit;

    @Schema(description = "实际调拨批次，空为未分批或拆行前单据")
    private String batchNo;

    @Schema(description = "批次有效期")
    private LocalDate expiryDate;

    @Schema(description = "登记时调出仓库的账面可用量快照")
    private BigDecimal bookQty;

    @Schema(description = "调拨数量")
    private BigDecimal transferQty;

    @Schema(description = "单价，按最近合格入库价、商品参考成本依次取值，仅用于金额登记")
    private BigDecimal unitPrice;

    @Schema(description = "金额 = 调拨数量 × 单价")
    private BigDecimal amount;

    @Schema(description = "备注")
    private String remark;
}
