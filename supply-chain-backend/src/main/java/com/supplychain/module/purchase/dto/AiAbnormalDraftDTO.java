package com.supplychain.module.purchase.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 异常处理草稿出参：归类、处置建议与回复正文都是模型原文，页面可改，发送仍走既有的处理与响应接口。
 * 本环节不落业务表，aiTaskId 只是提交时回写采纳的句柄。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiAbnormalDraftDTO {

    private Long abnormalId;

    private Long orderId;

    private String orderNo;

    /** AiTaskType.Risk 名：高风险要逐字段确认，本环节只起草不自动发送 */
    private String riskLevel;

    /** READY-本轮或回查拿到草稿，NONE-没有可回查的草稿，其余是 AiErrorCode 名 */
    private String aiReason;

    private String aiMessage;

    /** ai_task_log 主键，处理或代响应时原样带回做采纳回写 */
    private Long aiTaskId;

    private String model;

    private LocalDateTime generatedTime;

    /** 命中登记类型的编码；模型发明出来的分类一律丢弃 */
    private String suggestedCategory;

    private String suggestedCategoryLabel;

    /** 工单当前的归类标签，面板用它说明「建议改到哪、现在是什么」，不必让页面再传一遍异常类型 */
    private String currentCategoryLabel;

    /** 命中处理方式枚举的编码，处理弹窗按它预选；建议里点到两项以上时不猜 */
    private Integer suggestedHandleMethod;

    private String suggestedHandleMethodLabel;

    /** 【处理建议】原文 */
    private String advice;

    /** 【回复草稿】原文；模型认为信息不足时为空 */
    private String replyDraft;
}
