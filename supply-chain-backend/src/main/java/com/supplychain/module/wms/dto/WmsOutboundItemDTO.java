package com.supplychain.module.wms.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 出库明细行
 *
 * @author supply-chain
 * @since 2026-11-19
 */
@Data
@Schema(description = "出库明细行")
public class WmsOutboundItemDTO {

    @Schema(description = "明细ID")
    private Long id;

    @Schema(description = "采购单明细ID，采购退货用于按行核对已退数量")
    private Long orderItemId;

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

    @Schema(description = "实际出库批次号；一行需求跨批次扣减时按消费到的批次拆成多行")
    private String batchNo;

    @Schema(description = "有效期至")
    private LocalDate expiryDate;

    @Schema(description = "出库数量")
    private BigDecimal outboundQty;

    @Schema(description = "出库单价，按采购明细单价、入参单价、最近合格入库价、商品参考成本依次取值")
    private BigDecimal unitPrice;

    @Schema(description = "出库金额 = 出库数量 × 出库单价")
    private BigDecimal amount;

    @Schema(description = "备注")
    private String remark;
}
