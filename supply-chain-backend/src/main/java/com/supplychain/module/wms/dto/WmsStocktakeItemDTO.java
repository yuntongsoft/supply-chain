package com.supplychain.module.wms.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 盘点明细行
 *
 * @author LiuShengDong
 * @since 2026-11-21
 */
@Data
@Schema(description = "盘点明细行")
public class WmsStocktakeItemDTO {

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

    @Schema(description = "批次号；null 为商品级盘点（抽盘/追加），空串为未分批库存，其余为实际批次")
    private String batchNo;

    @Schema(description = "有效期至")
    private LocalDate expiryDate;

    @Schema(description = "账面数量，待审核时为登记时点快照，审核生效后为实时库存")
    private BigDecimal bookQty;

    @Schema(description = "实盘数量，null 表示未盘（全盘漏盘按账面保留），0 表示盘空")
    private BigDecimal actualQty;

    @Schema(description = "该商品在门店仓的在途占用数量，仅详情接口回填")
    private BigDecimal lockedQty;

    @Schema(description = "该商品在门店仓最近一次出库时间，仅详情接口回填；为空表示没有出库记录")
    private LocalDateTime lastOutboundTime;

    @Schema(description = "差异数量 = 实盘 - 账面，正为盘盈、负为盘亏")
    private BigDecimal diffQty;

    @Schema(description = "单价，按最近合格入库价、商品参考成本依次取值，仅用于差异金额估值")
    private BigDecimal unitPrice;

    @Schema(description = "差异金额 = 差异数量 × 单价")
    private BigDecimal diffAmount;

    @Schema(description = "备注")
    private String remark;
}
