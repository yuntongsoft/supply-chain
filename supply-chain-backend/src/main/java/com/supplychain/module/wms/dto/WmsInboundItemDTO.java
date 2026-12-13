package com.supplychain.module.wms.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 入库明细行
 *
 * @author supply-chain
 * @since 2026-11-18
 */
@Data
@Schema(description = "入库明细行")
public class WmsInboundItemDTO {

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

    @Schema(description = "批次号，收货入库时由系统生成；空为未分批（历史行与手工入库）")
    private String batchNo;

    @Schema(description = "生产日期")
    private LocalDate productionDate;

    @Schema(description = "有效期至")
    private LocalDate expiryDate;

    @Schema(description = "应收数量，取采购明细数量")
    private BigDecimal expectedQty;

    @Schema(description = "实收数量")
    private BigDecimal receivedQty;

    @Schema(description = "合格入库数量 = 实收 - 破损，只有该数量进库存")
    private BigDecimal qualifiedQty;

    @Schema(description = "破损数量，不进库存")
    private BigDecimal damagedQty;

    @Schema(description = "短缺数量 = 实际发货量 - 实收")
    private BigDecimal shortageQty;

    @Schema(description = "采购单价")
    private BigDecimal unitPrice;

    @Schema(description = "入库金额 = 合格数量 × 采购单价")
    private BigDecimal amount;

    @Schema(description = "备注")
    private String remark;
}
