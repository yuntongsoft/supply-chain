package com.supplychain.common.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 全仓唯一的出网 HTTP 出口（AI-outbound-scan 门禁的白名单类）。
 * 使用 JDK 自带 HttpClient，不引入 Spring AI；单例复用连接池，禁止跟随重定向。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Slf4j
@Component
public class JdkAiClient implements AiClient {

    /** 建连超时固定 5 秒：地址不通要快速失败，不能等满业务超时 */
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);

    /** 上游错误响应只保留前若干字符，避免把整页 HTML 塞进日志与错误列 */
    private static final int MAX_ERROR_BODY_CHARS = 512;

    /** 结束原因本应是短枚举，超长的按上游脏值处理，不拼进给管理员看的结论句 */
    private static final int MAX_FINISH_REASON_CHARS = 24;

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    public JdkAiClient(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                // 302 会把 Authorization 头带到别的 host，密钥可能随之出境
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(CONNECT_TIMEOUT)
                .build();
    }

    @Override
    public AiChatResponse chat(AiEndpoint endpoint, AiChatRequest request) {
        long startedAt = System.currentTimeMillis();
        String body;
        try {
            body = objectMapper.writeValueAsString(buildPayload(endpoint, request));
        } catch (Exception e) {
            log.warn("[AI] 请求体序列化失败: model={}", endpoint.displayName(), e);
            return AiChatResponse.fail(AiErrorCode.BAD_JSON, 0, "请求体序列化失败", elapsed(startedAt));
        }

        HttpRequest httpRequest;
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(endpoint.chatUrl()))
                    .timeout(Duration.ofMillis(Math.max(1000, request.timeoutMs())))
                    .header("Content-Type", "application/json; charset=utf-8")
                    .header("Accept", "application/json");
            // 本地 Ollama/vLLM 一般不设密钥：留空就不发这个头，发一个空 Bearer 反而让部分网关直接回 401
            if (endpoint.apiKey() != null && !endpoint.apiKey().isBlank()) {
                builder.header("Authorization", "Bearer " + endpoint.apiKey());
            }
            httpRequest = builder
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build();
        } catch (Exception e) {
            // URI 非法属于配置错误，不调用模型也不重试
            return AiChatResponse.fail(AiErrorCode.CONN_ERROR, 0, "模型地址非法", elapsed(startedAt));
        }

        try {
            HttpResponse<String> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return parse(endpoint, response.statusCode(), response.body(), elapsed(startedAt), replyCap(request, endpoint));
        } catch (HttpTimeoutException e) {
            return AiChatResponse.fail(AiErrorCode.TIMEOUT, 0, "请求超时", elapsed(startedAt));
        } catch (UnknownHostException e) {
            return AiChatResponse.fail(AiErrorCode.CONN_ERROR, 0, "模型地址无法解析", elapsed(startedAt));
        } catch (IOException e) {
            return AiChatResponse.fail(AiErrorCode.CONN_ERROR, 0, "连接模型服务失败", elapsed(startedAt));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return AiChatResponse.fail(AiErrorCode.CONN_ERROR, 0, "调用被中断", elapsed(startedAt));
        }
    }

    private Map<String, Object> buildPayload(AiEndpoint endpoint, AiChatRequest request) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("model", endpoint.model());
        payload.put("messages", toMessages(request.messages()));
        payload.put("stream", false);
        Double temperature = request.temperature() != null ? request.temperature() : endpoint.temperature();
        if (temperature != null) {
            payload.put("temperature", temperature);
        }
        Integer maxTokens = replyCap(request, endpoint);
        if (maxTokens != null) {
            payload.put("max_tokens", maxTokens);
        }
        if (request.jsonMode() && endpoint.supportsJsonMode()) {
            payload.put("response_format", Map.of("type", "json_object"));
        }
        return payload;
    }

    /**
     * 本次实际生效的回复上限：调用侧没带就退到模型行配置，两者都没有才算「不限制」。
     * 空正文的结论要报出这个数，否则管理员只能猜是哪一档卡住了自己
     */
    private Integer replyCap(AiChatRequest request, AiEndpoint endpoint) {
        Integer cap = request.maxTokens() != null ? request.maxTokens() : endpoint.maxTokens();
        return cap == null || cap <= 0 ? null : cap;
    }

    private List<Map<String, Object>> toMessages(List<AiChatRequest.AiChatMessage> messages) {
        return messages.stream()
                .map(message -> Map.<String, Object>of("role", message.role(), "content", message.content()))
                .toList();
    }

    private AiChatResponse parse(AiEndpoint endpoint, int status, String rawBody, long durationMs, Integer maxTokens) {
        String body = rawBody == null ? "" : rawBody;
        if (status < 200 || status >= 300) {
            return AiChatResponse.fail(byStatus(status), status, truncate(body), durationMs);
        }
        JsonNode root;
        try {
            root = objectMapper.readTree(body);
        } catch (Exception e) {
            // 内网服务回 HTML 或纯文本时走这里：只归一句结论，不回显响应体
            String hint = looksLikeHtml(body) ? "返回的是网页而不是模型应答，通常是被网关重定向到登录页" : "模型返回内容不是 JSON";
            return AiChatResponse.fail(AiErrorCode.BAD_JSON, status, hint, durationMs);
        }
        if (root == null || root.isNull()) {
            return AiChatResponse.fail(AiErrorCode.BAD_JSON, status, "模型返回空响应", durationMs);
        }
        JsonNode choice = root.path("choices").isArray() && !root.path("choices").isEmpty()
                ? root.path("choices").get(0) : null;
        if (choice == null) {
            return AiChatResponse.fail(AiErrorCode.BAD_JSON, status, truncate(body), durationMs);
        }
        String content = choice.path("message").path("content").asText("");
        String finishReason = choice.path("finish_reason").asText(null);
        JsonNode usage = root.path("usage");
        Integer promptTokens = usage.hasNonNull("prompt_tokens") ? usage.path("prompt_tokens").asInt() : null;
        Integer completionTokens = usage.hasNonNull("completion_tokens") ? usage.path("completion_tokens").asInt() : null;
        if (content.isBlank()) {
            // 上限吃满是配置不够，不是「内容解析不了」：报成后者会把人指向网络或模型故障
            boolean cutByBudget = "length".equals(finishReason);
            return AiChatResponse.fail(cutByBudget ? AiErrorCode.TOKEN_LIMIT : AiErrorCode.BAD_JSON,
                    status, emptyContentHint(finishReason, maxTokens), durationMs);
        }
        return AiChatResponse.ok(content, finishReason, promptTokens, completionTokens, durationMs);
    }

    /**
     * 200 却空正文的两种成因要分开说：思考模型把回复上限全花在思维链上时 finish_reason=length，
     * 这一类有明确的处置动作（把回复上限调大或留空），不说出来管理员只会反复点重试；
     * 上限的数值要跟着报出来，同一个问题第一次能答第二次被吃满时，只有这个数字能说明是配置不够而不是模型坏了。
     * 审核拦截与端点自己回空是另一类，只能把上游给的原因原样带出来。
     */
    private String emptyContentHint(String finishReason, Integer maxTokens) {
        if ("length".equals(finishReason)) {
            return maxTokens == null
                    ? "回复上限用尽但正文为空，思考模型的思维链会先吃掉这段上限——这次没设回复上限，请在模型管理里填一个足够覆盖思维链的值"
                    : "回复上限用尽但正文为空，思考模型的思维链会先吃掉这段上限——本次上限 " + maxTokens
                            + " token，把它调大或留空（留空即用模型默认）";
        }
        if (finishReason == null || finishReason.isBlank() || finishReason.length() > MAX_FINISH_REASON_CHARS) {
            return "模型返回内容为空";
        }
        return "模型返回内容为空（结束原因 " + finishReason + "）";
    }

    private AiErrorCode byStatus(int status) {
        return switch (status) {
            case 401, 403 -> AiErrorCode.UPSTREAM_AUTH;
            case 429 -> AiErrorCode.RATE_LIMITED;
            default -> status >= 500 ? AiErrorCode.UPSTREAM_5XX : AiErrorCode.UPSTREAM_4XX;
        };
    }

    private boolean looksLikeHtml(String body) {
        String head = body.stripLeading();
        return head.startsWith("<") || head.toLowerCase().startsWith("<!doctype");
    }

    private String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() <= MAX_ERROR_BODY_CHARS ? value : value.substring(0, MAX_ERROR_BODY_CHARS) + "…";
    }

    private long elapsed(long startedAt) {
        return System.currentTimeMillis() - startedAt;
    }
}
