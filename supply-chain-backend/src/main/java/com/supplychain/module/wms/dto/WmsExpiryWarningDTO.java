package com.supplychain.module.wms.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 临期预警行，粒度为批次
 *
 * @author LiuShengDong
 * @since 2026-12-13
 */
@Data
@Schema(description = "临期预警行")
public class WmsExpiryWarningDTO {

    @Schema(description = "库存行ID")
    private Long id;

    @Schema(description = "门店ID")
    private Long storeId;

    @Schema(description = "门店名称")
    private String storeName;

    @Schema(description = "商品ID")
    private Long productId;

    @Schema(description = "商品编码")
    private String productCode;

    @Schema(description = "商品名称")
    private String productName;

    @Schema(description = "规格")
    private String specification;

    @Schema(description = "单位")
    private String unit;

    @Schema(description = "批次号，空为未分批")
    private String batchNo;

    @Schema(description = "生产日期")
    private LocalDate productionDate;

    @Schema(description = "有效期至")
    private LocalDate expiryDate;

    @Schema(description = "距有效期天数，当天到期为 0，已过期为负数")
    private Integer daysToExpiry;

    @Schema(description = "预警档位：expired 已过期、within7 7天内到期、warning 预警期内")
    private String status;

    @Schema(description = "账面数量")
    private BigDecimal quantity;

    @Schema(description = "可用数量 = 账面 - 调拨在途占用")
    private BigDecimal availableQty;
}
