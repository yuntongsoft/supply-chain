package com.supplychain.module.store.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 门店要货单详情 DTO
 *
 * @author supply-chain
 * @since 2026-06-08
 */
@Data
@Schema(description = "门店要货单详情")
public class StorePurchaseRequestDTO {

    @Schema(description = "要货单ID")
    private Long id;

    @Schema(description = "要货单号")
    private String requestNo;

    @Schema(description = "门店ID")
    private Long storeId;

    @Schema(description = "门店名称")
    private String storeName;

    @Schema(description = "期望到货时间")
    private LocalDateTime expectedArrivalTime;

    @Schema(description = "紧急程度")
    private String urgentLevel;

    @Schema(description = "状态")
    private String status;

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "商品摘要")
    private String goodsSummary;

    @Schema(description = "商品数量")
    private Integer itemCount;

    @Schema(description = "供应商数量")
    private Integer supplierCount;

    @Schema(description = "预估总价")
    private BigDecimal estimatedTotalPrice;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "更新时间")
    private LocalDateTime updateTime;

    @Schema(description = "商品明细列表")
    private List<StorePurchaseRequestItemDTO> items;
}
