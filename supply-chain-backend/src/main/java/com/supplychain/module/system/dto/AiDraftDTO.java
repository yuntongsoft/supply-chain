package com.supplychain.module.system.dto;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 业务页回查草稿用的窄出参：只给重建一次建议所需的结构化引用与依据文字。
 * 模型地址、密钥、脱敏留痕这些审计字段留在调用记录页，不随业务弹窗下发。
 *
 * @author supply-chain
 * @since 2026-12-06
 */
@Data
@Builder
public class AiDraftDTO {

    /** ai_task_log 主键，提交接口带回它做采纳回写 */
    private Long logId;

    /** draft_values 原文：只装结构化引用，金额与自由文本不在其中 */
    private String draftValues;

    private String rationale;

    private BigDecimal confidence;

    /** 生成当时的模型显示名快照 */
    private String model;

    private LocalDateTime generatedTime;
}
