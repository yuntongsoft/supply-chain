package com.supplychain.module.wms.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 库存列表行
 *
 * @author supply-chain
 * @since 2026-11-18
 */
@Data
@Schema(description = "门店库存行")
public class WmsInventoryDTO {

    @Schema(description = "库存行ID")
    private Long id;

    @Schema(description = "仓库ID")
    private Long warehouseId;

    @Schema(description = "门店ID")
    private Long storeId;

    @Schema(description = "门店名称，仅管理端跨门店查询时回填")
    private String storeName;

    @Schema(description = "商品ID")
    private Long productId;

    @Schema(description = "批次号，空为未分批")
    private String batchNo;

    @Schema(description = "生产日期")
    private LocalDate productionDate;

    @Schema(description = "有效期至")
    private LocalDate expiryDate;

    @Schema(description = "距有效期天数，负数表示已过期，空表示未登记效期")
    private Integer daysToExpiry;

    @Schema(description = "效期状态：expired 已过期、expiring 临期、normal 正常，未登记效期为空")
    private String expiryStatus;

    @Schema(description = "入库来源供应商ID")
    private Long supplierId;

    @Schema(description = "商品编码")
    private String productCode;

    @Schema(description = "商品名称")
    private String productName;

    @Schema(description = "规格")
    private String specification;

    @Schema(description = "计量单位，字典 product_unit")
    private String unit;

    @Schema(description = "账面在库数量，单位为 unit")
    private BigDecimal quantity;

    @Schema(description = "调拨在途占用数量，锁定期间不可用于出库、盘点与再次调拨")
    private BigDecimal lockedQty;

    @Schema(description = "可用数量 = 库存数量 - 占用数量")
    private BigDecimal availableQty;

    @Schema(description = "库存单位成本（移动加权平均）")
    private BigDecimal unitCost;

    @Schema(description = "库存金额 = 库存数量 × 单位成本")
    private BigDecimal amount;

    @Schema(description = "最近变动时间")
    private LocalDateTime updateTime;
}
