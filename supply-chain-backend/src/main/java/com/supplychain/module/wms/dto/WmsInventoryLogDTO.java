package com.supplychain.module.wms.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 库存流水行
 *
 * @author supply-chain
 * @since 2026-11-18
 */
@Data
@Schema(description = "库存流水行")
public class WmsInventoryLogDTO {

    @Schema(description = "流水ID")
    private Long id;

    @Schema(description = "仓库ID")
    private Long warehouseId;

    @Schema(description = "门店ID")
    private Long storeId;

    @Schema(description = "门店名称，仅管理端跨门店查询时回填")
    private String storeName;

    @Schema(description = "商品ID")
    private Long productId;

    @Schema(description = "商品编码")
    private String productCode;

    @Schema(description = "商品名称")
    private String productName;

    @Schema(description = "计量单位，字典 product_unit")
    private String unit;

    @Schema(description = "批次号，空为未分批")
    private String batchNo;

    @Schema(description = "生产日期")
    private LocalDate productionDate;

    @Schema(description = "有效期至")
    private LocalDate expiryDate;

    @Schema(description = "入库来源供应商ID")
    private Long supplierId;

    @Schema(description = "变动类型：1-6、14、16 为入库方向，7-13、15 为出库方向，字典 wms_change_type")
    private String changeType;

    @Schema(description = "带符号变动数量：入库为正、出库为负")
    private BigDecimal changeQty;

    @Schema(description = "变动前数量")
    private BigDecimal beforeQty;

    @Schema(description = "变动后数量 = 变动前数量 + 变动数量")
    private BigDecimal afterQty;

    @Schema(description = "本次变动的成本单价：入库取入账后均价、出库取出库前均价")
    private BigDecimal unitCost;

    @Schema(description = "成本金额 = 变动数量 × 成本单价，入库为正、出库为负")
    private BigDecimal costAmount;

    @Schema(description = "来源单据类型：wms_inbound_order-入库单 init-期初回补入库单")
    private String sourceType;

    @Schema(description = "来源单据编号，即入库单号")
    private String sourceNo;

    @Schema(description = "操作人名称")
    private String operatorName;

    @Schema(description = "操作时间")
    private LocalDateTime operateTime;

    @Schema(description = "备注")
    private String remark;
}
