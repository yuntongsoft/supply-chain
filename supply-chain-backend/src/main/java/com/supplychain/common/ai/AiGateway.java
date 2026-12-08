package com.supplychain.common.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.supplychain.common.config.AiProperties;
import com.supplychain.module.system.entity.AiTaskLog;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * AI 起草的唯一业务入口：判开关 → 选模型 → 脱敏 → 调用模型 → 校验响应 → 落 ai_task_log → 失败降级。
 * 任何模型侧失败都只返回「不可用」，不抛给业务，更不让业务事务陪着回滚；
 * 关闸与无模型两条路径不新建日志行，串联行则按原行置为跳过并写清原因。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiGateway {

    /** 只有网络与上游类错误重试，退避按次递增 */
    private static final int[] BACKOFF_MS = {1000, 3000};

    private static final String RATIONALE_KEY = "rationale";
    private static final String CONFIDENCE_KEY = "confidence";
    private static final String SCAN_PREFIX = "SCAN:";
    private static final String FINISH_LENGTH = "length";
    private static final String MOCK_TEXT = "本地模拟响应（ai.mock=true），未发起模型调用";

    /** 排障日志里的载荷首段长度，超过就只给摘要不给全文 */
    private static final int LOG_HEAD_CHARS = 400;

    /** 依据位的展示位宽：抽屉里一段话读不完就该整条丢弃，而不是截半句交付 */
    private static final int RATIONALE_MAX_CHARS = 600;

    /** 正文位（回复草稿、风险摘要）比依据位宽，但同样不接受无限长文本 */
    private static final int BODY_MAX_CHARS = 1200;

    /**
     * 连通测试的固定超时：管理员放宽 timeout_ms 是留给本地大模型首字的，不能顺带把「测试连通」按钮挂住十几分钟。
     * 取 20s 是因为本地模型首次加载权重就要十几秒，收得太紧会把能用的端点报成连不通。
     */
    private static final int PROBE_TIMEOUT_MS = 20000;

    /**
     * 探针的回复上限：正文只要 "OK" 或 {"ok":true}，但思考模型会先把这段预算花在思维链上，
     * 带围栏的写法也要占几个 token，收得太紧会把能用的端点报成「返回内容为空」或半截对象。
     * 128 就是「太紧」那一档：几百 token 的思维链足以吃满它，探针自己造出空正文再判端点有问题。
     */
    private static final int PROBE_MAX_TOKENS = 1024;

    private final AiSwitchGuard switchGuard;
    private final AiModelResolver modelResolver;
    private final AiDataSanitizer dataSanitizer;
    private final AiPromptCatalog promptCatalog;
    private final AiTaskLedger ledger;
    private final AiFailureText failureText;
    private final AiClient aiClient;
    private final AiProperties properties;
    private final ObjectMapper objectMapper;

    /**
     * 一次起草调用。业务层只提供结构化 payload 与业务范围，拿不到 HttpClient 与密钥。
     */
    public AiCallResult call(AiCallRequest request) {
        AiTaskType task = Objects.requireNonNull(request.getTask(), "AI 环节标识不能为空");
        AiEnd end = request.getEnd() == null ? AiEnd.ADMIN : request.getEnd();

        AiSwitchGuard.State gate = switchGuard.gate(task);
        if (!gate.enabled()) {
            return shortCircuit(request, AiErrorCode.AI_DISABLED, gate.message());
        }

        int declared = request.getDeclaredLevel() == null ? task.getDataLevel() : request.getDeclaredLevel();
        AiTaskLog row = newHead(request, task, end, declared);
        if (declared > task.getDataLevel()) {
            // 调用侧把分级写高就是让 S2 出境，宁可落一行拒发记录，不能让越级静默发生
            return abandon(request, row, AiErrorCode.SENSITIVE_BLOCKED,
                    "环节 " + task.getCode() + " 登记上限 S" + task.getDataLevel() + "，本次声明 S" + declared, null);
        }

        AiEndpoint endpoint = request.getModelId() == null
                ? modelResolver.resolve(task, declared)
                : modelResolver.resolveById(request.getModelId());
        if (endpoint == null) {
            return shortCircuit(request, AiErrorCode.NO_MODEL, AiErrorCode.NO_MODEL.getMessage());
        }
        row.setModelId(endpoint.modelId());
        row.setModel(endpoint.displayName());
        if (task.isRequireJson() && !endpoint.supportsJsonMode()) {
            // 不退化成「发自由文本再抽 JSON」：抽到半截结构是静默的字段错位
            return shortCircuit(request, AiErrorCode.NO_MODEL, "该环节要求 JSON 输出，所选模型未声明支持");
        }
        if (isBlank(endpoint.chatUrl())) {
            return abandon(request, row, AiErrorCode.CONN_ERROR, "模型基址为空或无法解析成对话端点", null);
        }
        if (missingCredential(endpoint)) {
            return abandon(request, row, AiErrorCode.CREDENTIAL_ERROR, AiErrorCode.CREDENTIAL_ERROR.getMessage(), endpoint.apiKey());
        }

        AiSanitized sanitized = dataSanitizer.sanitize(task, request.getPayload(), endpoint.sensitivityLevel());
        Set<String> blocked = new LinkedHashSet<>(sanitized.blockedFields());
        row.setMaskedChars(sanitized.maskedChars());
        row.setPayloadDigest(ledger.digest(sanitized.prompt()));
        row.setPromptChars(sanitized.prompt().length());
        if (properties.isLogPayload()) {
            // 日志文件没有分级隔离，排障时最多落到脱敏后的首段，原文进来就等于二次外泄
            log.debug("[AI载荷] task={} model={} chars={} masked={} digest={} head={}",
                    task.getCode(), endpoint.modelId(), row.getPromptChars(), row.getMaskedChars(),
                    row.getPayloadDigest(), head(sanitized.prompt()));
        }
        row.setBlockedFields(join(blocked));
        if (sanitized.blocked()) {
            return abandon(request, row, AiErrorCode.SENSITIVE_BLOCKED, "出网前复扫命中：" + scanHits(blocked), endpoint.apiKey());
        }
        if (!sanitized.missingInputs().isEmpty()) {
            // 拿不到必需输入时不调用模型，也不回落成「按最宽范围放行」
            return abandon(request, row, AiErrorCode.MISSING_INPUT,
                    "缺少必需输入：" + String.join("、", sanitized.missingInputs()), endpoint.apiKey());
        }

        AiChatRequest chat = new AiChatRequest(
                messages(task, sanitized.prompt(), request),
                task.isRequireJson(), endpoint.temperature(), endpoint.maxTokens(), endpoint.timeoutMs());
        Attempted attempted = properties.isMock()
                ? new Attempted(mockResponse(task, request), 0, 1)
                : invoke(endpoint, chat);
        AiChatResponse response = attempted.response();
        String apiKey = endpoint.apiKey();
        row.setDurationMs(attempted.totalMs());
        row.setReplyChars(response.content() == null ? 0 : response.content().length());
        row.setTokenInput(response.promptTokens());
        row.setTokenOutput(response.completionTokens());
        if (!response.success()) {
            AiErrorCode code = response.errorCode() == null ? AiErrorCode.CONN_ERROR : response.errorCode();
            return abandon(request, row, code, failureText.describe(response, apiKey, AiTaskLedger.ERROR_DETAIL_MAX), apiKey);
        }
        if (FINISH_LENGTH.equals(response.finishReason())) {
            return abandon(request, row, AiErrorCode.TOKEN_LIMIT,
                    "模型回复被上限截断（回复上限偏小），本次草稿置空", apiKey);
        }

        String filtered = dataSanitizer.inboundFilter(response.content(), end);
        if (filtered == null) {
            // 入站命中 S3 是整条丢弃，不做打码后交付：模型能把上送时剔掉的内容编回来
            return abandon(request, row, AiErrorCode.INBOUND_BLOCKED,
                    "模型回复中出现个人信息或凭据串，整条结果已丢弃", apiKey);
        }

        Map<String, Object> values = null;
        Set<String> dropped = new LinkedHashSet<>();
        BigDecimal confidence = null;
        String rationale;
        String text = null;
        if (task.isRequireJson()) {
            JsonNode root = readObject(filtered);
            if (root == null) {
                return abandon(request, row, AiErrorCode.BAD_JSON, "要求结构化输出的任务，模型回复不是完整 JSON 对象", apiKey);
            }
            values = new LinkedHashMap<>();
            Set<String> output = request.getOutputFields() == null ? Set.of() : request.getOutputFields();
            for (Iterator<String> it = root.fieldNames(); it.hasNext(); ) {
                String key = it.next();
                if (RATIONALE_KEY.equals(key) || CONFIDENCE_KEY.equals(key)) {
                    continue;
                }
                // 强类型草稿类里没有的字段一律丢弃并留痕，这是「超出允许字段即拒」的落点
                if (!output.isEmpty() && !output.contains(key)) {
                    dropped.add("OUT:" + key);
                    continue;
                }
                values.put(key, objectMapper.convertValue(root.get(key), Object.class));
            }
            confidence = confidence(root.get(CONFIDENCE_KEY));
            rationale = root.path(RATIONALE_KEY).asText("");
        } else {
            text = dataSanitizer.restore(filtered, sanitized.aliases());
            rationale = filtered;
        }
        blocked.addAll(dropped);
        row.setBlockedFields(join(blocked));
        if (task.isRequireJson() && isBlank(rationale)) {
            // 只给数不给理由的草稿人只能猜，交付出去只会拉低采纳率，不如不交付
            return abandon(request, row, AiErrorCode.NO_RATIONALE, AiErrorCode.NO_RATIONALE.getMessage(), apiKey);
        }
        String deliveredRationale = dataSanitizer.restore(rationale, sanitized.aliases());
        // 三条交付判据只在网关这一处收口：环节 Support 各抄一份迟早会写成五份口径不一致的过滤器
        AiTextGuard.Verdict verdict = AiTextGuard.deliver(
                task.isRequireJson() ? deliveredRationale : text,
                task.isRequireJson() ? RATIONALE_MAX_CHARS : BODY_MAX_CHARS,
                factValues(request.getPayload()),
                request.getTextPhrases());
        if (!verdict.passed()) {
            if (!task.isRequireJson()) {
                // 正文本身没通过复核，这一路就没有可交付的东西了，按失败降级而不是把原样文本递出去
                return abandon(request, row, AiErrorCode.TEXT_UNVERIFIED, verdict.blockedReason(), apiKey);
            }
            // 结构化值照常交付，说明位换成固定句子；库里也不留未通过的原文，回查路径会把它当依据递出去
            deliveredRationale = AiTextGuard.BLOCKED_TEXT;
            row.setErrorMsg(AiErrorCode.TEXT_UNVERIFIED.name());
            row.setErrorDetail(verdict.blockedReason());
        }

        row.setStatus(AiTaskLedger.STATUS_GENERATED);
        row.setDraftValues(values == null ? null : toJson(values));
        row.setRationale(deliveredRationale);
        row.setConfidence(confidence);
        Long aiTaskId = persist(request, row);
        if (attempted.attempts() > 1) {
            log.info("[AI调用] 重试后成功: task={}, attempts={}, durationMs={}", task.getCode(), attempted.attempts(), attempted.totalMs());
        }
        return AiCallResult.builder()
                .success(true)
                .aiTaskId(aiTaskId)
                .values(values == null ? Map.of() : values)
                .droppedFields(dropped)
                .text(text)
                // 依据文本只给管理端：门店端与供应商端的出参类没有这一字段，网关也不往递
                .rationale(end == AiEnd.ADMIN ? deliveredRationale : null)
                .confidence(confidence)
                .model(endpoint.displayName())
                .durationMs(attempted.totalMs())
                .maskedChars(sanitized.maskedChars())
                .blockedFields(blocked)
                .build();
    }

    /**
     * 连通测试：固定探针、不含业务数据、不写 ai_task_log，且不受总闸约束——
     * 总闸管的是「起草」，关闸后连配模型都不能测，等于把配置页锁死。
     *
     * @return supportsJsonMode 为 null 表示这次探不出来（超时或回复不是完整对象），调用侧保留原值——
     *         原值可能是上次探测的结论，也可能是管理员显式声明的
     */
    public AiProbeResult probe(AiEndpoint endpoint) {
        if (isBlank(endpoint.chatUrl())) {
            return AiProbeResult.fail(AiErrorCode.CONN_ERROR, "模型基址为空或无法解析成对话端点", 0);
        }
        if (missingCredential(endpoint)) {
            return AiProbeResult.fail(AiErrorCode.CREDENTIAL_ERROR, AiErrorCode.CREDENTIAL_ERROR.getMessage(), 0);
        }
        if (properties.isMock()) {
            return AiProbeResult.ok(0, Boolean.TRUE);
        }
        AiChatResponse text = aiClient.chat(endpoint, probeRequest(false));
        if (!text.success()) {
            return AiProbeResult.fail(text.errorCode(),
                    failureText.describe(text, endpoint.apiKey(), AiTaskLedger.ERROR_DETAIL_MAX), text.durationMs());
        }
        AiChatResponse json = aiClient.chat(endpoint.forcingJsonMode(), probeRequest(true));
        Boolean supportsJsonMode = null;
        if (json.success() && readObject(json.content()) != null) {
            supportsJsonMode = Boolean.TRUE;
        } else if (json.errorCode() == AiErrorCode.UPSTREAM_4XX || json.errorCode() == AiErrorCode.BAD_JSON) {
            supportsJsonMode = Boolean.FALSE;
        }
        return new AiProbeResult(true, null, "连通正常", text.durationMs() + json.durationMs(), supportsJsonMode);
    }

    /** 两条探针共用一个上限：文本探针过短会把思考模型判成空回复，JSON 探针过短会把对象截成半截 */
    private AiChatRequest probeRequest(boolean json) {
        String prompt = json ? "只输出一个 JSON 对象，形如 {\"ok\":true}" : "只回复 OK 两个字母";
        return new AiChatRequest(List.of(AiChatRequest.AiChatMessage.text("user", prompt)), json, 0.0,
                PROBE_MAX_TOKENS, PROBE_TIMEOUT_MS);
    }

    private Attempted invoke(AiEndpoint endpoint, AiChatRequest chat) {
        int limit = Math.max(0, properties.getRetry());
        long totalMs = 0;
        int attempts = 0;
        AiChatResponse last = null;
        for (int attempt = 0; attempt <= limit; attempt++) {
            if (attempt > 0 && !waitBeforeRetry(attempt - 1)) {
                break;
            }
            AiChatResponse response = aiClient.chat(endpoint, chat);
            attempts++;
            totalMs += response.durationMs();
            last = response;
            if (response.success() || response.errorCode() == null || !response.errorCode().isRetryable()) {
                break;
            }
            log.warn("[AI调用] 第 {} 次未成功，准备重试: model={}, code={}", attempts, endpoint.displayName(), response.errorCode());
        }
        return new Attempted(last, totalMs, attempts);
    }

    /**
     * @return false 表示线程被中断，调用侧立即停止重试并把已拿到的结果按失败降级
     */
    private boolean waitBeforeRetry(int index) {
        try {
            Thread.sleep(BACKOFF_MS[Math.min(index, BACKOFF_MS.length - 1)]);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private List<AiChatRequest.AiChatMessage> messages(AiTaskType task, String payloadJson, AiCallRequest request) {
        List<AiChatRequest.AiChatMessage> messages = new ArrayList<>(2);
        String system = promptCatalog.systemPrompt(task);
        if (!system.isBlank()) {
            messages.add(AiChatRequest.AiChatMessage.text("system", system));
        }
        String user = isBlank(request.getUserPrompt())
                ? "【本次输入数据】\n" + payloadJson
                : request.getUserPrompt() + "\n\n【本次输入数据】\n" + payloadJson;
        List<String> images = request.getImageDataUrls();
        messages.add(images == null || images.isEmpty()
                ? AiChatRequest.AiChatMessage.text("user", user)
                : AiChatRequest.AiChatMessage.images("user", user, images));
        return messages;
    }

    /**
     * 本地离线链路：把 payload 里同名字段原样递回，让串联与回写在无外网、无模型时也能跑通
     */
    private AiChatResponse mockResponse(AiTaskType task, AiCallRequest request) {
        if (!task.isRequireJson()) {
            return AiChatResponse.ok(MOCK_TEXT, "stop", 0, 0, 0);
        }
        Map<String, Object> values = new LinkedHashMap<>();
        Map<String, Object> payload = request.getPayload();
        if (payload != null && request.getOutputFields() != null) {
            for (String field : request.getOutputFields()) {
                Object value = payload.get(field);
                if (value != null) {
                    values.put(field, value);
                }
            }
        }
        values.put(RATIONALE_KEY, MOCK_TEXT);
        values.put(CONFIDENCE_KEY, 0.5);
        String body = toJson(values);
        return AiChatResponse.ok(body == null ? "{}" : body, "stop", 0, 0, 0);
    }

    private AiTaskLog newHead(AiCallRequest request, AiTaskType task, AiEnd end, int declared) {
        AiTaskLog row = new AiTaskLog();
        row.setTaskType(task.getCode());
        row.setBizType(request.getBizType());
        row.setBizId(request.getBizId());
        row.setStoreId(request.getStoreId());
        row.setSupplierId(request.getSupplierId());
        row.setEndCode(end.getCode());
        row.setNeedLevel(declared);
        row.setTriggerType(request.getTriggerType() == null ? AiTrigger.CLICK.code() : request.getTriggerType());
        row.setPromptVersion(AiPromptCatalog.VERSION);
        row.setSanitizerVersion(AiPatterns.VERSION);
        row.setInputDigest(ledger.digest(toJson(request.getPayload())));
        row.setMaskedChars(0);
        row.setDurationMs(0L);
        return row;
    }

    private AiCallResult shortCircuit(AiCallRequest request, AiErrorCode code, String detail) {
        if (request.getPendingLogId() != null) {
            ledger.skip(request.getPendingLogId(), code, detail);
        }
        return AiCallResult.fail(code, detail, null);
    }

    private AiCallResult abandon(AiCallRequest request, AiTaskLog row, AiErrorCode code, String detail, String apiKey) {
        row.setStatus(AiTaskLedger.STATUS_FAILED);
        row.setErrorMsg(code.name());
        row.setErrorDetail(failureText.finish(detail, apiKey, AiTaskLedger.ERROR_DETAIL_MAX));
        return AiCallResult.fail(code, row.getErrorDetail(), persist(request, row));
    }

    /**
     * 串联场景更新已有 status=0 行，手动点击场景新插一行
     */
    private Long persist(AiCallRequest request, AiTaskLog row) {
        if (request.getPendingLogId() != null) {
            return ledger.update(request.getPendingLogId(), row) ? request.getPendingLogId() : null;
        }
        return ledger.record(row);
    }

    private JsonNode readObject(String content) {
        try {
            JsonNode root = objectMapper.readTree(content);
            return root != null && root.isObject() ? root : null;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 置信度统一落在 0~1，越界按上限截，不给前端一个看起来像百分比的数
     */
    private BigDecimal confidence(JsonNode node) {
        if (node == null || node.isNull() || node.isContainerNode()) {
            return null;
        }
        try {
            BigDecimal value = new BigDecimal(node.asText().trim());
            if (value.compareTo(BigDecimal.ONE) > 0) {
                return BigDecimal.ONE;
            }
            return value.compareTo(BigDecimal.ZERO) < 0 ? BigDecimal.ZERO : value;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 把本次上送的事实摊平成可比对的字符串：明细行里的数量与比率都在 rows 里，
     * 只摊顶层会让「按建议量 200」这类正常引用被判成凭空数字
     */
    private List<String> factValues(Map<String, Object> payload) {
        List<String> values = new ArrayList<>();
        collectFacts(payload, values, 0);
        return values;
    }

    private void collectFacts(Object node, List<String> target, int depth) {
        // 报表问答的目录要走到 payload→datasets→节点→summary→行→值 共五层，
        // 收得太浅会让目录里的数字进不了可比对集合，依据引用它就被判成凭空数字
        if (node == null || depth > 6) {
            return;
        }
        if (node instanceof Map<?, ?> map) {
            map.values().forEach(value -> collectFacts(value, target, depth + 1));
        } else if (node instanceof Collection<?> list) {
            list.forEach(value -> collectFacts(value, target, depth + 1));
        } else {
            target.add(String.valueOf(node));
        }
    }

    private String scanHits(Set<String> blocked) {
        List<String> hits = new ArrayList<>();
        for (String item : blocked) {
            if (item.startsWith(SCAN_PREFIX)) {
                hits.add(item.substring(SCAN_PREFIX.length()));
            }
        }
        return hits.isEmpty() ? "白名单与分级拦截之外的残留" : String.join("、", hits);
    }

    private String join(Set<String> values) {
        return values == null || values.isEmpty() ? null : String.join(",", values);
    }

    private String head(String prompt) {
        return prompt.length() <= LOG_HEAD_CHARS ? prompt : prompt.substring(0, LOG_HEAD_CHARS) + "…";
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            log.warn("[AI网关] 序列化失败: {}", e.getMessage());
            return null;
        }
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /**
     * 本地/内网接入允许不填密钥（Ollama、vLLM 默认无鉴权），云端缺密钥才拦：
     * 一刀切拦空密钥会把本地联调常用的 http://localhost:11434 这类地址挡在门外
     */
    private boolean missingCredential(AiEndpoint endpoint) {
        return isBlank(endpoint.apiKey())
                && !Integer.valueOf(AiUrlSupport.ENDPOINT_LOCAL).equals(endpoint.endpointType());
    }

    private record Attempted(AiChatResponse response, long totalMs, int attempts) {
    }
}
