package com.supplychain.common.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.List;
import java.util.concurrent.TimeoutException;

/**
 * 失败结论归一：网关与连通测试共用同一处，避免两处各写一份文案。
 * 加工顺序定死为「先替换明文密钥 → 再脱敏 → 再按列宽截断」，写反的后果是静默的：
 * 先截断会把手机号切成正则认不出的形态，漏掉替换会把密钥留在给前端看的提示里。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Component
public class AiFailureText {

    /** cause 链遍历深度上限，防止自引用链死循环 */
    private static final int MAX_CAUSE_DEPTH = 8;

    /** 上游 JSON 里原因句的取值顺序 */
    private static final List<String> MESSAGE_KEYS = List.of("message", "errmsg", "error_msg", "error_description");

    private static final String HTML_HINT = "返回的是网页而不是模型应答，通常是被网关重定向到登录页";

    private final ObjectMapper objectMapper;

    public AiFailureText(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * 由异常生成结论句，用于非 HTTP 类失败
     */
    public String describe(Throwable error, String apiKey, int maxChars) {
        AiErrorCode code = classify(error);
        String detail = switch (code) {
            case TIMEOUT -> "请求超时";
            case CONN_ERROR -> rootMessage(error);
            default -> error == null || error.getMessage() == null ? "调用失败" : error.getMessage();
        };
        return finish(code.getMessage() + (detail.isBlank() ? "" : "：" + detail), apiKey, maxChars);
    }

    /**
     * 由客户端响应生成结论句：状态码翻人话，上游给了原因句就一并带上
     */
    public String describe(AiChatResponse response, String apiKey, int maxChars) {
        AiErrorCode code = response.errorCode() == null ? AiErrorCode.CONN_ERROR : response.errorCode();
        StringBuilder text = new StringBuilder(code.getMessage());
        if (response.httpStatus() > 0) {
            text.append("（HTTP ").append(response.httpStatus()).append('）');
        }
        String upstream = upstreamMessage(response.errorBody());
        if (!upstream.isBlank()) {
            text.append('：').append(upstream);
        }
        return finish(text.toString(), apiKey, maxChars);
    }

    /**
     * 把文本里的明文密钥换成占位、跑一遍 S3 正则，最后按列宽截断
     */
    public String finish(String text, String apiKey, int maxChars) {
        String value = text == null ? "" : text;
        if (apiKey != null && !apiKey.isBlank()) {
            value = value.replace(apiKey, "***");
        }
        value = AiMask.mask(value);
        if (value.length() > maxChars) {
            value = value.substring(0, Math.max(0, maxChars - 1)) + "…";
        }
        return value;
    }

    private AiErrorCode classify(Throwable error) {
        Throwable cursor = error;
        for (int depth = 0; cursor != null && depth < MAX_CAUSE_DEPTH; depth++) {
            if (cursor instanceof SocketTimeoutException || cursor instanceof TimeoutException) {
                return AiErrorCode.TIMEOUT;
            }
            if (cursor instanceof UnknownHostException || cursor instanceof ConnectException
                    || cursor instanceof NoRouteToHostException) {
                return AiErrorCode.CONN_ERROR;
            }
            cursor = cursor.getCause() == cursor ? null : cursor.getCause();
        }
        return AiErrorCode.CONN_ERROR;
    }

    private String rootMessage(Throwable error) {
        Throwable cursor = error;
        String message = null;
        for (int depth = 0; cursor != null && depth < MAX_CAUSE_DEPTH; depth++) {
            if (cursor.getMessage() != null && !cursor.getMessage().isBlank()) {
                message = cursor.getMessage();
            }
            cursor = cursor.getCause() == cursor ? null : cursor.getCause();
        }
        return message == null ? "连接模型服务失败" : message;
    }

    private String upstreamMessage(String body) {
        if (body == null || body.isBlank()) {
            return "";
        }
        String head = body.stripLeading();
        if (head.startsWith("<")) {
            return HTML_HINT;
        }
        try {
            JsonNode root = objectMapper.readTree(body);
            JsonNode node = root;
            if (root.hasNonNull("error") && root.path("error").isObject()) {
                node = root.path("error");
            }
            if (node.hasNonNull("message")) {
                return node.path("message").asText("");
            }
            for (String key : MESSAGE_KEYS) {
                if (root.hasNonNull(key)) {
                    return root.path(key).asText("");
                }
            }
            return "";
        } catch (Exception e) {
            // 非 JSON 的错误体不整段回显，只留一句结论
            return head.length() > 120 ? head.substring(0, 120) + "…" : head;
        }
    }
}
