package com.supplychain.module.dashboard.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 首页待办事项行：Mapper 把各类待办单据按同一列形 UNION 出来，文案与落点由 Service 补齐
 *
 * @author supply-chain
 * @since 2026-12-09
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "首页待办事项行")
public class DashboardPendingRowDTO {

    @Schema(description = "单据类型，与统计卡片 type 同一套取值")
    private String docType;

    @Schema(description = "业务ID")
    private Long businessId;

    @Schema(description = "单号")
    private String code;

    @Schema(description = "相关方：门店名/供应商名/商品名")
    private String subject;

    @Schema(description = "状态码")
    private String statusCode;

    @Schema(description = "要货紧急程度，仅要货单有值")
    private String urgentLevel;

    @Schema(description = "询价截止时间，仅询价单有值")
    private LocalDateTime deadline;

    @Schema(description = "补货建议数量，仅补货建议有值")
    private BigDecimal suggestedQty;

    @Schema(description = "单据创建时间")
    private LocalDateTime createTime;
}
