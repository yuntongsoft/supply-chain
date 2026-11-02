package com.supplychain.module.inquiry.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 询价单详情 DTO
 *
 * @author supply-chain
 * @since 2026-06-15
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "询价单详情")
public class InquiryOrderDetailDTO {

    @Schema(description = "询价单ID")
    private Long id;

    @Schema(description = "询价单号")
    private String inquiryNo;

    @Schema(description = "询价方式")
    private String inquiryMode;

    @Schema(description = "关联的要货单ID列表")
    private List<Long> aggregateIds;

    @Schema(description = "供应商ID列表")
    private List<Long> supplierIds;

    @Schema(description = "截止时间")
    private LocalDateTime deadline;

    @Schema(description = "有效天数")
    private Integer validDays;

    @Schema(description = "供货要求")
    private String supplyRequirement;

    @Schema(description = "状态")
    private String status;

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "报价数量")
    private Integer quoteCount;

    @Schema(description = "商品数量")
    private Integer productCount;

    @Schema(description = "明细列表")
    private List<InquiryOrderItemDTO> items;
}
