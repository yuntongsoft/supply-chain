package com.supplychain.module.purchase.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 采购单详情 DTO（管理端）
 *
 * @author supply-chain
 * @since 2026-06-15
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "采购单详情")
public class PurchaseOrderAdminDTO {

    @Schema(description = "采购单ID")
    private Long id;

    @Schema(description = "采购单号")
    private String orderNo;

    @Schema(description = "询价单ID")
    private Long inquiryId;

    @Schema(description = "报价单ID")
    private Long quoteId;

    @Schema(description = "供应商ID")
    private Long supplierId;

    @Schema(description = "供应商名称")
    private String supplierName;

    @Schema(description = "总金额")
    private BigDecimal totalAmount;

    @Schema(description = "状态编码")
    private String status;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "更新时间")
    private LocalDateTime updateTime;

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "预计到货时间")
    private LocalDateTime deliveryTime;

    @Schema(description = "制单人姓名，仅总部直接采购的单据有值")
    private String operatorName;

    @Schema(description = "审核人姓名")
    private String auditName;

    @Schema(description = "审核时间")
    private LocalDateTime auditTime;

    @Schema(description = "审核意见")
    private String auditRemark;

    @Schema(description = "商品明细列表")
    private List<PurchaseOrderItemAdminDTO> items;
}
