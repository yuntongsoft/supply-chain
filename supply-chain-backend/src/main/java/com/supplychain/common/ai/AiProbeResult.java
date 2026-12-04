package com.supplychain.common.ai;

/**
 * 连通测试结论：耗时、是否支持 JSON 输出、一句给人看的结论。
 * 探针不含业务数据，结果只写回 ai_model 的连通测试列，不落 ai_task_log。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
public record AiProbeResult(boolean success,
                            AiErrorCode errorCode,
                            String message,
                            long durationMs,
                            Boolean supportsJsonMode) {

    public static AiProbeResult ok(long durationMs, Boolean supportsJsonMode) {
        return new AiProbeResult(true, null, "连通正常", durationMs, supportsJsonMode);
    }

    public static AiProbeResult fail(AiErrorCode code, String message, long durationMs) {
        return new AiProbeResult(false, code, message, durationMs, null);
    }
}
