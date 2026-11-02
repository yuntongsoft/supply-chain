package com.supplychain.module.supplier.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * 供应商统计 DTO，汇总供应商的报价、中标、绑定商品与履约指标
 *
 * @author supply-chain
 * @since 2026-06-19
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "供应商统计信息")
public class SupplierStatisticsDTO {

    @Schema(description = "累计报价数")
    private Integer totalQuotes;

    @Schema(description = "中标订单数")
    private Integer winCount;

    @Schema(description = "绑定商品数")
    private Integer boundProductCount;

    @Schema(description = "评分")
    private BigDecimal score;
}
