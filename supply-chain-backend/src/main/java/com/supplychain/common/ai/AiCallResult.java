package com.supplychain.common.ai;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 网关返回给业务层的结果：成功带结构化字段与依据，失败带错误码与一句结论。
 * 业务层拿不到 HttpClient、密钥与模型地址，只能拿到这些。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Data
@Builder
public class AiCallResult {

    /** 本次 AI 值是否可交付：false 时业务只用规则基准，不抛异常 */
    private boolean success;

    /** ai_task_log 行 ID，供提交接口回写采纳；未落库的短路返回为 null */
    private Long aiTaskId;

    private AiErrorCode errorCode;

    /** 给人看的结论句，已按「替换密钥 → 脱敏 → 截断」加工 */
    private String errorMessage;

    /** 结构化草稿字段，键集合恰好是请求声明的 outputFields 与模型返回的交集 */
    private Map<String, Object> values;

    /** 模型多返回、强类型草稿类里没有的键，同步进 blocked_fields */
    private Set<String> droppedFields;

    /** 文字类任务（风险摘要、回复草稿）的回复正文，已过入站过滤与别名回填 */
    private String text;

    /** 模型依据，仅管理端可下发；本字段为空时整条 AI 值不交付 */
    private String rationale;

    private BigDecimal confidence;

    /** 本次实际使用的模型显示名，只给管理端且不含地址与密钥 */
    private String model;

    private long durationMs;

    private int maskedChars;

    private Set<String> blockedFields;

    public static AiCallResult fail(AiErrorCode code, String message, Long aiTaskId) {
        return AiCallResult.builder()
                .success(false)
                .errorCode(code)
                .errorMessage(message == null ? code.getMessage() : message)
                .aiTaskId(aiTaskId)
                .build();
    }

    public String stringValue(String key) {
        Object value = values == null ? null : values.get(key);
        return value == null ? null : String.valueOf(value);
    }

    /**
     * 模型给出的数量/单价可能带单位或空串，转不了就当没给，不能回 0 冒充有效建议
     */
    public BigDecimal decimalValue(String key) {
        Object value = values == null ? null : values.get(key);
        if (value == null) {
            return null;
        }
        if (value instanceof BigDecimal decimal) {
            return decimal;
        }
        if (value instanceof Number number) {
            return new BigDecimal(number.toString());
        }
        String text = String.valueOf(value).trim();
        if (text.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public Long longValue(String key) {
        BigDecimal value = decimalValue(key);
        return value == null ? null : value.longValue();
    }

    @SuppressWarnings("unchecked")
    public List<Object> listValue(String key) {
        Object value = values == null ? null : values.get(key);
        return value instanceof List<?> list ? (List<Object>) list : List.of();
    }
}
