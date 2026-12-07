package com.supplychain.module.inquiry.vo;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 忽略一条 AI 评标建议的请求
 *
 * @author supply-chain
 * @since 2026-12-06
 */
@Data
public class AiEvaluationDismissVO {

    /**
     * ai_task_log 主键，取自评标建议出参；只动这一行，不做「忽略本单全部建议」的批量语义
     */
    @NotNull(message = "AI 任务ID不能为空")
    private Long aiTaskId;
}
