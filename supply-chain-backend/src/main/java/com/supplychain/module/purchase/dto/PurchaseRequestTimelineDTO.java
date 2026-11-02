package com.supplychain.module.purchase.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 要货单流程时间轴 DTO
 *
 * @author supply-chain
 * @since 2026-06-08
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "要货单流程时间轴")
public class PurchaseRequestTimelineDTO {

    @Schema(description = "时间节点标题（如：提交成功、审核通过等）")
    private String title;

    @Schema(description = "时间节点详细描述")
    private String detail;

    @Schema(description = "时间戳（格式化后的时间字符串）")
    private String time;

    @Schema(description = "是否激活（已完成）")
    private Boolean active;

    @Schema(description = "节点类型：request-要货, audit-审核, inquiry-询价, quote-报价, purchase-采购, delivery-配送, receipt-收货")
    private String type;

    @Schema(description = "关联ID（如询价单ID、采购单ID等）")
    private Long relatedId;

    @Schema(description = "关联编号（如询价单号、采购单号等）")
    private String relatedNo;
}
