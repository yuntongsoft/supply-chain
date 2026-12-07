package com.supplychain.module.inquiry.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 评标建议出参：本地七维得分是基准列，AI 只在其上给推荐位次与依据。
 * 关闸、本环节关了 LLM、无可用模型三种情况都照常返回 200 与这份得分，
 * 只在 aiReason/aiMessage 上说明为什么没有推荐，规则列不受开关影响。
 *
 * @author supply-chain
 * @since 2026-12-06
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiBidEvaluationDTO {

    private Long inquiryId;

    private String inquiryNo;

    /** AiTaskType.Risk 名。定标是高风险，前端只允许逐行确认，不提供一键全部采纳 */
    private String riskLevel;

    /** READY 或 AiErrorCode 名；回查接口本轮没有调用时为 NONE */
    private String aiReason;

    /** 给采购员看的一句话，说明为什么这次没有 AI 推荐 */
    private String aiMessage;

    /** ai_task_log 主键，定标提交时带回来做采纳回写 */
    private Long aiTaskId;

    private String model;

    private BigDecimal confidence;

    /** 模型依据，仅管理端下发 */
    private String rationale;

    private LocalDateTime generatedTime;

    private List<ItemSuggestion> items;

    /** 一条询价明细：本地排名、模型推荐位与该推荐行的门店分配 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ItemSuggestion {

        private Long inquiryItemId;

        /** 对比弹窗按商品分页签，回查时要用它把建议行对到当前签上 */
        private Long productId;

        private String productCode;

        private String productName;

        /** 本次询价需求量，不是扣掉别家中标后的剩余量 */
        private BigDecimal demandQuantity;

        /** 组内全部报价行，顺序即本地得分排名 */
        private List<CandidateScore> candidates;

        /** 模型推荐的供应商序号，指向 candidates.supplierIndex；为空表示本轮没有推荐 */
        private Integer aiSupplierIndex;

        private Long aiQuoteId;

        private Long aiQuoteItemId;

        /** 推荐行的分店分配，与「自动分配」按钮同一套算法与分母 */
        private List<AllocationRow> allocations;

        /** 不能自动分配时给原因；能分配但盖不住本次需求时给覆盖比例；两者都没有时为 null */
        private String allocationNote;
    }

    /** 一条待评报价行及其分项得分 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CandidateScore {

        /** 组内行序，与送模型的 supplierIndex 同一个值 */
        private int supplierIndex;

        private Long quoteId;

        private Long quoteItemId;

        private Long supplierId;

        private String supplierName;

        /** 加权总分，一个可用维度都没有时为 null */
        private BigDecimal score;

        private Integer rank;

        /** 只有拿到数据的维度在这里，面板按 code 上色 */
        private List<DimensionScore> dimensions;

        /** 缺数据的维度 code，权重已按其余维度归一 */
        private List<String> missing;

        /** 单价非正这类填了不可能值的情况，置底而不是剔除后归一 */
        private boolean dataAbnormal;

        private String reason;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DimensionScore {

        private String code;

        private String label;

        private BigDecimal score;
    }

    /** 推荐行的分店分配，quantity 就是点「保存分配」时要提交的那个数 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AllocationRow {

        private Long storeId;

        private String storeName;

        /** 门店原始要货量 */
        private BigDecimal demandQuantity;

        /** 本次分给该门店的量 */
        private BigDecimal quantity;

        /** 同一明细上其他供应商已占掉的量 */
        private BigDecimal allocatedByOthers;

        private String note;
    }
}
