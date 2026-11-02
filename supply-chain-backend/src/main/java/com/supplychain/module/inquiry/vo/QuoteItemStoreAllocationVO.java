package com.supplychain.module.inquiry.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 评标门店分配更新请求 VO
 *
 * @author supply-chain
 * @since 2026-06-16
 */
@Data
@Schema(description = "评标门店分配更新请求")
public class QuoteItemStoreAllocationVO {

    @NotNull(message = "报价明细ID不能为空")
    @Schema(description = "报价明细ID", required = true)
    private Long quoteItemId;

    @Valid
    @NotNull(message = "门店分配列表不能为空")
    @Schema(description = "门店分配列表", required = true)
    private List<StoreAllocation> storeAllocations;

    /**
     * 内部类：单个门店的分配信息
     */
    @Data
    @Schema(description = "门店分配信息")
    public static class StoreAllocation {

        @NotNull(message = "门店ID不能为空")
        @Schema(description = "门店ID", required = true)
        private Long storeId;

        @Schema(description = "门店名称")
        private String storeName;

        @Schema(description = "门店要货数量（原始需求）")
        private BigDecimal demandQuantity;

        @NotNull(message = "供应数量不能为空")
        @Schema(description = "该供应商对该门店的供应数量（分配数量）", required = true)
        private BigDecimal quantity;
    }
}
