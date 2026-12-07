package com.supplychain.module.purchase.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 审批风险摘要出参：规则信号是主体，模型只多给一句话。AI 未开启、没有可用模型或摘要没通过复核时，
 * signals 与各项可比数值照常返回，只有 aiSummary 为空——风险核对这件事不能因为模型不可用就消失。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApprovalRiskDTO {

    /** purchase_request / purchase_order，与 ai_task_log.biz_type 同一取值 */
    private String docType;

    private Long docId;

    private String docNo;

    /** AiTaskType.APPROVAL_RISK 的风险位 */
    private String riskLevel;

    private Integer itemCount;

    private BigDecimal totalQty;

    /** 历史基线窗口天数 */
    private Integer historyDays;

    /** 同店同品的历史单次平均量合计，样本不足时为空 */
    private BigDecimal historyAvgQty;

    /** 参与历史均值的单据数，小于 2 就不构成可比基准 */
    private Integer historyDocs;

    /** 与本单同店同品、仍在流程里的其他单据数 */
    private Integer duplicateCount;

    /** 供核对的其他单据号，最多三个 */
    private List<String> duplicateDocs;

    /** 现有库存加在途能撑几天，本品无销量记录时为空 */
    private Integer stockCoverageDays;

    /** 覆盖天数的判定基准，取自补货策略的复核周期 */
    private Integer coverageFloorDays;

    private String urgentLevel;

    private String urgentLabel;

    private List<ApprovalRiskSignalDTO> signals;

    /** 需要重点看哪几行 */
    private List<ApprovalRiskItemDTO> focusItems;

    /** 模型给的一句话摘要；未通过交付判据时为空 */
    private String aiSummary;

    /** READY-拿到摘要，NONE-本次只核对规则未调用模型，其余是 AiErrorCode 名 */
    private String aiReason;

    private String aiMessage;

    private Long aiTaskId;

    private String model;

    private LocalDateTime generatedTime;
}
