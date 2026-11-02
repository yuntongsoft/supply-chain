package com.supplychain.module.inquiry.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 询价单统计数据 DTO
 *
 * @author supply-chain
 * @since 2026-06-12
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "询价单统计数据")
public class InquiryStatisticsDTO {

    @Schema(description = "询价中数量")
    private Integer inquiringCount;

    @Schema(description = "已报价数量")
    private Integer quotedCount;

    @Schema(description = "已完成数量")
    private Integer completedCount;

    @Schema(description = "已关闭数量")
    private Integer closedCount;

    @Schema(description = "已过期数量")
    private Integer expiredCount;

    @Schema(description = "总数量")
    private Integer totalCount;
}
