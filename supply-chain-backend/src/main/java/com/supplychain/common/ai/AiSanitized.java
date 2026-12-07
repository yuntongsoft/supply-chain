package com.supplychain.common.ai;

import java.util.Map;
import java.util.Set;

/**
 * @param prompt        可直接进 messages 的文本，已过白名单、匿名化与打码
 * @param maskedChars   被替换掉的原字符数，落 ai_task_log.masked_chars
 * @param blockedFields 被剔除的字段与命中类型，落 blocked_fields
 * @param aliases       匿名代号 → 真实主体，仅在单次调用内存活，回填后才返回前端
 * @param blocked       出网前复扫仍命中 S3，调用方必须中止并按 SENSITIVE_BLOCKED 记一行
 * @param missingInputs 缺失的必需输入字段，非空即视为「拿不到必需输入」，不调用模型
 * @author supply-chain
 * @since 2026-12-04
 */
public record AiSanitized(String prompt,
                          int maskedChars,
                          Set<String> blockedFields,
                          Map<String, String> aliases,
                          boolean blocked,
                          Set<String> missingInputs) {
}
