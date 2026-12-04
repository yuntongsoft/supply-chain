package com.supplychain.common.ai;

/**
 * 客户端单次调用的归一结果：成功带内容与 token 用量，失败带错误码与上游响应片段
 *
 * @author supply-chain
 * @since 2026-12-04
 */
public record AiChatResponse(boolean success,
                             int httpStatus,
                             String content,
                             String finishReason,
                             Integer promptTokens,
                             Integer completionTokens,
                             AiErrorCode errorCode,
                             String errorBody,
                             long durationMs) {

    public static AiChatResponse ok(String content, String finishReason, Integer promptTokens,
                                    Integer completionTokens, long durationMs) {
        return new AiChatResponse(true, 200, content, finishReason, promptTokens, completionTokens,
                null, null, durationMs);
    }

    public static AiChatResponse fail(AiErrorCode code, int httpStatus, String errorBody, long durationMs) {
        return new AiChatResponse(false, httpStatus, null, null, null, null, code, errorBody, durationMs);
    }
}
