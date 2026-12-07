package com.supplychain.module.purchase.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 采购单草稿建议出参：行与门店一律按采购单当前明细重列，模型只贡献建议数量与一句说明。
 * 草稿由建单事务提交后的串联任务生成，打开预编辑弹窗时可能还没跑完，
 * 那种情况本单明细照常返回，只在 aiReason 上说明为什么没有建议。
 *
 * @author supply-chain
 * @since 2026-12-06
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiPurchaseDraftDTO {

    private Long orderId;

    private String orderNo;

    /** AiTaskType.Risk 名。改数量会影响门店收货，前端只提供逐行查看，不做一键采纳 */
    private String riskLevel;

    /** READY 或 NONE；本轮没有可回查的草稿时为 NONE */
    private String aiReason;

    /** ai_task_log 主键，预编辑保存时带回来做采纳回写 */
    private Long aiTaskId;

    private String model;

    private BigDecimal confidence;

    /** 模型依据，仅管理端下发 */
    private String rationale;

    private LocalDateTime generatedTime;

    private List<RowSuggestion> rows;

    /** 一条采购明细行（同一中标报价行按门店拆出的若干行归并成一行） */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RowSuggestion {

        /** 与出境的 quoteItemKey 同一个值：有 quote_item_id 时用它，直采单退回 "POI" + 采购明细行 ID */
        private String rowKey;

        private String productCode;

        private String productName;

        private String unit;

        /** 本单该行的实际采购合计 */
        private BigDecimal currentQuantity;

        /** 模型建议的合计；与 currentQuantity 相同或模型没给时为 null，前端不提示 */
        private BigDecimal suggestedQuantity;

        /** 模型对该行的调整说明 */
        private String remark;

        private List<AllocationSuggestion> allocations;
    }

    /** 行内单个门店的数量建议；改门店数量要去门店分配，本弹窗只改单价与备注 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AllocationSuggestion {

        private Long storeId;

        private String storeName;

        private BigDecimal currentQuantity;

        private BigDecimal suggestedQuantity;
    }
}
