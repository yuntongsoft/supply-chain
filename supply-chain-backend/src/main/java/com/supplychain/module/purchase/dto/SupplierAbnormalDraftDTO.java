package com.supplychain.module.purchase.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 供应商端异常回复草稿。
 *
 * <p>出参类里没有归类、处理建议与依据字段：供应商端不下发模型生成的自由文本理由，
 * 我方允许的处置方式也不进这一端的 prompt；这里的 {@code replyDraft} 是供应商自己要发出正文，
 * 填进输入框后仍需本人确认。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Data
@Builder
@Schema(description = "供应商异常回复草稿")
public class SupplierAbnormalDraftDTO {

    @Schema(description = "异常记录ID")
    private Long abnormalId;

    /** READY-拿到草稿，NONE-没有草稿可回查，其余是 AiErrorCode 名 */
    @Schema(description = "起草结果码，前端按码给态")
    private String aiReason;

    /** 失败时是给供应商的下一步动作，成功时只在有补充要说时给 */
    @Schema(description = "一句话说明，无内容时为 null")
    private String aiMessage;

    @Schema(description = "AI 任务ID，响应异常时带回用于回写采纳；没有草稿时为 null")
    private Long aiTaskId;

    @Schema(description = "回复草稿正文，可直接编辑后再提交")
    private String replyDraft;

    @Schema(description = "草稿生成时间")
    private LocalDateTime generatedTime;
}
