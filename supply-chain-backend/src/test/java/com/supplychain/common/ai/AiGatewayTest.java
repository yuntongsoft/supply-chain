package com.supplychain.common.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.supplychain.common.config.AiProperties;
import com.supplychain.module.system.entity.AiTaskLog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 网关分支表：关闸、越级、无模型、缺口令、缺输入、入站拦截、无理由、截断、重试，
 * 每一条都必须「只降级不抛异常」并把结论落进 ai_task_log，否则模型侧故障会带着业务事务一起回滚。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@ExtendWith(MockitoExtension.class)
class AiGatewayTest {

    private static final String FAKE_MOBILE = "13812345678";
    private static final String FAKE_KEY = "sk-abcdefghij1234";

    @Mock
    private AiSwitchGuard switchGuard;
    @Mock
    private AiModelResolver modelResolver;
    @Mock
    private AiTaskLedger ledger;
    @Mock
    private AiClient aiClient;

    private AiProperties properties;
    private AiGateway gateway;

    @BeforeEach
    void setUp() {
        properties = new AiProperties();
        properties.setMock(false);
        properties.setRetry(0);
        ObjectMapper mapper = new ObjectMapper();
        gateway = new AiGateway(switchGuard, modelResolver, new AiDataSanitizer(mapper),
                new AiPromptCatalog(), ledger, new AiFailureText(mapper), aiClient, properties, mapper);
    }

    @Test
    void closedGateMustNotCallModelNorInsertRow() {
        when(switchGuard.gate(AiTaskType.REPLENISHMENT))
                .thenReturn(new AiSwitchGuard.State(false, AiSwitchGuard.Reason.VALUE_OFF));

        AiCallResult result = gateway.call(AiCallRequest.builder()
                .task(AiTaskType.REPLENISHMENT).payload(replenishmentPayload()).build());

        assertFalse(result.isSuccess());
        assertEquals(AiErrorCode.AI_DISABLED, result.getErrorCode());
        assertTrue(result.getErrorMessage().contains("关闭"));
        verifyNoInteractions(aiClient, ledger, modelResolver);
    }

    /** 串联行已经落库，关闸时要把它置为跳过并写清原因，不能留一条永远待执行的行 */
    @Test
    void closedGateMustSkipThePendingChainRow() {
        when(switchGuard.gate(AiTaskType.REPLENISHMENT))
                .thenReturn(new AiSwitchGuard.State(false, AiSwitchGuard.Reason.TASK_DISABLED));

        AiCallResult result = gateway.call(AiCallRequest.builder()
                .task(AiTaskType.REPLENISHMENT).pendingLogId(88L).payload(replenishmentPayload()).build());

        assertEquals(AiErrorCode.AI_DISABLED, result.getErrorCode());
        verify(ledger).skip(eq(88L), eq(AiErrorCode.AI_DISABLED), any());
        verify(ledger, never()).record(any());
    }

    /** 调用侧把分级写高就是让 S2 出境，宁可落一行拒发记录也不能静默发生 */
    @Test
    void declaredLevelAboveTaskCeilingMustBeRefusedWithTrace() {
        givenOpenGate();

        AiCallResult result = gateway.call(AiCallRequest.builder()
                .task(AiTaskType.REPLENISHMENT).declaredLevel(2).payload(replenishmentPayload()).build());

        assertEquals(AiErrorCode.SENSITIVE_BLOCKED, result.getErrorCode());
        AiTaskLog row = capturedRecord();
        assertEquals(AiTaskLedger.STATUS_FAILED, row.getStatus().intValue());
        assertEquals("SENSITIVE_BLOCKED", row.getErrorMsg());
        assertTrue(row.getErrorDetail().contains("S2"));
        verifyNoInteractions(aiClient);
    }

    @Test
    void noCapableModelMustDegradeWithoutLoggingANewRow() {
        givenOpenGate();
        when(modelResolver.resolve(any(), anyInt())).thenReturn(null);

        AiCallResult result = gateway.call(AiCallRequest.builder()
                .task(AiTaskType.REPLENISHMENT).payload(replenishmentPayload()).build());

        assertEquals(AiErrorCode.NO_MODEL, result.getErrorCode());
        verify(ledger, never()).record(any());
        verifyNoInteractions(aiClient);
    }

    /** 要求 JSON 的环节不退化成「发自由文本再抽 JSON」：抽到半截结构是静默的字段错位 */
    @Test
    void jsonTaskMustRejectModelWithoutJsonMode() {
        givenOpenGate();
        when(modelResolver.resolveById(9L)).thenReturn(endpoint(1, FAKE_KEY, false, 2));

        AiCallResult result = gateway.call(AiCallRequest.builder()
                .task(AiTaskType.BID_EVALUATION).modelId(9L).payload(bidPayload()).build());

        assertEquals(AiErrorCode.NO_MODEL, result.getErrorCode());
        verifyNoInteractions(aiClient);
    }

    @Test
    void cloudModelWithoutKeyMustFailAsCredentialError() {
        givenOpenGate();
        when(modelResolver.resolve(any(), anyInt())).thenReturn(endpoint(1, "", false, 1));

        AiCallResult result = gateway.call(AiCallRequest.builder()
                .task(AiTaskType.APPROVAL_RISK).payload(approvalPayload()).build());

        assertEquals(AiErrorCode.CREDENTIAL_ERROR, result.getErrorCode());
        assertEquals(AiTaskLedger.STATUS_FAILED, capturedRecord().getStatus().intValue());
        verifyNoInteractions(aiClient);
    }

    /** 本地 Ollama/vLLM 默认无鉴权，一刀切拦空密钥会把内网部署挡在门外 */
    @Test
    void localModelWithoutKeyMustStillBeCallable() {
        givenOpenGate();
        when(modelResolver.resolve(any(), anyInt())).thenReturn(endpoint(0, "", false, 1));
        when(aiClient.chat(any(), any())).thenReturn(AiChatResponse.ok("金额较上月持平，未见异常放大", "stop", 10, 5, 800));

        AiCallResult result = gateway.call(AiCallRequest.builder()
                .task(AiTaskType.APPROVAL_RISK).payload(approvalPayload()).build());

        assertTrue(result.isSuccess());
        assertEquals("金额较上月持平，未见异常放大", result.getText());
        assertEquals(AiTaskLedger.STATUS_GENERATED, capturedRecord().getStatus().intValue());
    }

    @Test
    void rescanHitMustBlockExitBeforeAnyOutboundCall() {
        givenOpenGate();
        when(modelResolver.resolve(any(), anyInt())).thenReturn(endpoint(1, FAKE_KEY, true, 2));
        Map<String, Object> payload = replenishmentPayload();
        payload.put("availableQty", Long.parseLong(FAKE_MOBILE));

        AiCallResult result = gateway.call(AiCallRequest.builder()
                .task(AiTaskType.REPLENISHMENT).payload(payload).build());

        assertEquals(AiErrorCode.SENSITIVE_BLOCKED, result.getErrorCode());
        assertTrue(capturedRecord().getBlockedFields().contains("SCAN:MOBILE"));
        verifyNoInteractions(aiClient);
    }

    /** 必需输入缺失时不调用模型，也不回落成「按最宽范围放行」 */
    @Test
    void missingRequiredInputMustNotReachModel() {
        givenOpenGate();
        when(modelResolver.resolve(any(), anyInt())).thenReturn(endpoint(1, FAKE_KEY, true, 2));
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("storeCode", "  ");

        AiCallResult result = gateway.call(AiCallRequest.builder()
                .task(AiTaskType.REPLENISHMENT).payload(payload).build());

        assertEquals(AiErrorCode.MISSING_INPUT, result.getErrorCode());
        assertTrue(result.getErrorMessage().contains("storeCode"));
        verifyNoInteractions(aiClient);
    }

    @Test
    void happyPathMustDropUnknownKeysAndRestoreAliases() {
        givenOpenGate();
        when(modelResolver.resolve(any(), anyInt())).thenReturn(endpoint(1, FAKE_KEY, true, 2));
        when(ledger.record(any())).thenReturn(501L);
        when(aiClient.chat(any(), any())).thenReturn(AiChatResponse.ok(
                "{\"supplierIndex\":1,\"deliveryDays\":3,\"confidence\":0.7,"
                        + "\"rationale\":\"供应商#1 交期最短\",\"inventedField\":\"x\"}", "stop", 30, 12, 1500));

        AiCallResult result = gateway.call(AiCallRequest.builder()
                .task(AiTaskType.BID_EVALUATION).end(AiEnd.ADMIN)
                .payload(bidPayload()).outputFields(Set.of("supplierIndex", "deliveryDays")).build());

        assertTrue(result.isSuccess());
        assertEquals(Long.valueOf(501L), result.getAiTaskId());
        assertEquals(2, result.getValues().size());
        assertEquals(1L, (long) result.longValue("supplierIndex"));
        assertEquals(List.of("OUT:inventedField"), List.copyOf(result.getDroppedFields()));
        assertEquals("绿源蔬菜 交期最短", result.getRationale());
        assertEquals(0, result.getConfidence().compareTo(new BigDecimal("0.7")));
        AiTaskLog row = capturedRecord();
        assertEquals(AiTaskLedger.STATUS_GENERATED, row.getStatus().intValue());
        assertTrue(row.getDraftValues().contains("deliveryDays"));
        assertTrue(row.getBlockedFields().contains("OUT:inventedField"));
        assertFalse(row.getRationale().contains("供应商#"));
    }

    /** 上送内容里只能有匿名代号，真实供应商名不能出境 */
    @Test
    void outboundMessagesMustCarryAliasesOnly() {
        givenOpenGate();
        when(modelResolver.resolve(any(), anyInt())).thenReturn(endpoint(1, FAKE_KEY, true, 2));
        when(aiClient.chat(any(), any())).thenReturn(AiChatResponse.ok(
                "{\"supplierIndex\":1,\"rationale\":\"供应商#1 价格占优\"}", "stop", 10, 4, 900));

        gateway.call(AiCallRequest.builder().task(AiTaskType.BID_EVALUATION)
                .payload(bidPayload()).outputFields(Set.of("supplierIndex")).build());

        ArgumentCaptor<AiChatRequest> captor = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiClient).chat(any(), captor.capture());
        String userMessage = String.valueOf(captor.getValue().messages().get(1).content());
        assertTrue(userMessage.contains("供应商#1"));
        assertFalse(userMessage.contains("绿源蔬菜"));
        assertFalse(String.valueOf(captor.getValue().messages().get(0).content()).isBlank());
        assertTrue(captor.getValue().jsonMode());
    }

    /** 两端出参类没有依据字段，网关也不把自由文本递过去 */
    @Test
    void storeEndMustNotReceiveRationale() {
        givenOpenGate();
        when(modelResolver.resolve(any(), anyInt())).thenReturn(endpoint(1, FAKE_KEY, true, 2));
        when(aiClient.chat(any(), any())).thenReturn(AiChatResponse.ok(
                "{\"suggestedQty\":12,\"rationale\":\"该商品进价偏低\"}", "stop", 10, 4, 900));

        AiCallResult result = gateway.call(AiCallRequest.builder().task(AiTaskType.REPLENISHMENT)
                .end(AiEnd.STORE).payload(replenishmentPayload()).outputFields(Set.of("suggestedQty")).build());

        assertTrue(result.isSuccess());
        assertNull(result.getRationale());
        assertEquals(12L, (long) result.longValue("suggestedQty"));
    }

    @Test
    void replyCarryingPersonalDataMustBeDiscardedWhole() {
        givenOpenGate();
        when(modelResolver.resolve(any(), anyInt())).thenReturn(endpoint(1, FAKE_KEY, true, 2));
        when(aiClient.chat(any(), any())).thenReturn(AiChatResponse.ok(
                "{\"suggestedQty\":12,\"rationale\":\"联系司机 " + FAKE_MOBILE + "\"}", "stop", 10, 4, 900));

        AiCallResult result = gateway.call(AiCallRequest.builder().task(AiTaskType.REPLENISHMENT)
                .payload(replenishmentPayload()).outputFields(Set.of("suggestedQty")).build());

        assertEquals(AiErrorCode.INBOUND_BLOCKED, result.getErrorCode());
        assertFalse(result.isSuccess());
        assertEquals("INBOUND_BLOCKED", capturedRecord().getErrorMsg());
    }

    /** 只给数不给理由的草稿人只能猜，不如不交付 */
    @Test
    void jsonReplyWithoutRationaleMustNotBeDelivered() {
        givenOpenGate();
        when(modelResolver.resolve(any(), anyInt())).thenReturn(endpoint(1, FAKE_KEY, true, 2));
        when(aiClient.chat(any(), any())).thenReturn(AiChatResponse.ok(
                "{\"suggestedQty\":12,\"confidence\":0.9}", "stop", 10, 4, 900));

        AiCallResult result = gateway.call(AiCallRequest.builder().task(AiTaskType.REPLENISHMENT)
                .payload(replenishmentPayload()).outputFields(Set.of("suggestedQty")).build());

        assertEquals(AiErrorCode.NO_RATIONALE, result.getErrorCode());
        assertEquals(AiTaskLedger.STATUS_FAILED, capturedRecord().getStatus().intValue());
    }

    @Test
    void truncatedReplyMustReportTokenLimit() {
        givenOpenGate();
        when(modelResolver.resolve(any(), anyInt())).thenReturn(endpoint(1, FAKE_KEY, true, 2));
        when(aiClient.chat(any(), any())).thenReturn(AiChatResponse.ok(
                "{\"suggestedQty\":12,\"rationale\":\"按", "length", 10, 4, 900));

        AiCallResult result = gateway.call(AiCallRequest.builder().task(AiTaskType.REPLENISHMENT)
                .payload(replenishmentPayload()).outputFields(Set.of("suggestedQty")).build());

        assertEquals(AiErrorCode.TOKEN_LIMIT, result.getErrorCode());
    }

    @Test
    void unparsableJsonMustBeBadJsonInsteadOfBraceSlicing() {
        givenOpenGate();
        when(modelResolver.resolve(any(), anyInt())).thenReturn(endpoint(1, FAKE_KEY, true, 2));
        when(aiClient.chat(any(), any())).thenReturn(AiChatResponse.ok(
                "建议补 12 件，理由如下", "stop", 10, 4, 900));

        AiCallResult result = gateway.call(AiCallRequest.builder().task(AiTaskType.REPLENISHMENT)
                .payload(replenishmentPayload()).outputFields(Set.of("suggestedQty")).build());

        assertEquals(AiErrorCode.BAD_JSON, result.getErrorCode());
    }

    /** 只有网络与上游类错误重试，退避后仍失败按最后一次结论降级 */
    @Test
    void retryableFailureMustBeRetriedOnce() {
        givenOpenGate();
        properties.setRetry(1);
        when(modelResolver.resolve(any(), anyInt())).thenReturn(endpoint(1, FAKE_KEY, true, 2));
        when(aiClient.chat(any(), any()))
                .thenReturn(AiChatResponse.fail(AiErrorCode.TIMEOUT, 0, "", 15000))
                .thenReturn(AiChatResponse.fail(AiErrorCode.UPSTREAM_5XX, 503, "{\"message\":\"服务过载\"}", 200));

        AiCallResult result = gateway.call(AiCallRequest.builder().task(AiTaskType.REPLENISHMENT)
                .payload(replenishmentPayload()).outputFields(Set.of("suggestedQty")).build());

        assertEquals(AiErrorCode.UPSTREAM_5XX, result.getErrorCode());
        verify(aiClient, times(2)).chat(any(), any());
        assertTrue(result.getErrorMessage().contains("服务过载"));
        assertTrue(capturedRecord().getDurationMs() >= 15200L);
    }

    @Test
    void nonRetryableFailureMustCallModelOnlyOnce() {
        givenOpenGate();
        properties.setRetry(1);
        when(modelResolver.resolve(any(), anyInt())).thenReturn(endpoint(1, FAKE_KEY, true, 2));
        when(aiClient.chat(any(), any())).thenReturn(AiChatResponse.fail(AiErrorCode.UPSTREAM_AUTH, 401, "", 120));

        AiCallResult result = gateway.call(AiCallRequest.builder().task(AiTaskType.REPLENISHMENT)
                .payload(replenishmentPayload()).outputFields(Set.of("suggestedQty")).build());

        assertEquals(AiErrorCode.UPSTREAM_AUTH, result.getErrorCode());
        verify(aiClient, times(1)).chat(any(), any());
    }

    /**
     * 加工顺序要跑到截断那一支才算验证：结论前缀 18 字 + 密钥占位后的 45 字，把手机号起点顶到 988，
     * 正好跨过 1000 列宽。先截断会留下「13812345」这种正则认不出的片段，先脱敏交付的才是打码形态。
     */
    @Test
    void failureTextMustMaskAndReplaceKeyBeforeTruncating() {
        givenOpenGate();
        when(modelResolver.resolve(any(), anyInt())).thenReturn(endpoint(1, FAKE_KEY, true, 2));
        when(aiClient.chat(any(), any())).thenReturn(AiChatResponse.fail(AiErrorCode.UPSTREAM_4XX, 400,
                "{\"message\":\"invalid api key " + FAKE_KEY + "，配额不足 support@example.com，联系 "
                        + "详".repeat(925) + FAKE_MOBILE + "。请重试。\"}", 100));

        gateway.call(AiCallRequest.builder().task(AiTaskType.REPLENISHMENT)
                .payload(replenishmentPayload()).outputFields(Set.of("suggestedQty")).build());

        String detail = capturedRecord().getErrorDetail();
        assertEquals(AiTaskLedger.ERROR_DETAIL_MAX, detail.length(), "超出列宽的结论必须截断");
        assertTrue(detail.endsWith("…"));
        assertTrue(detail.contains(FAKE_MOBILE.substring(0, 3) + "****" + FAKE_MOBILE.substring(7)),
                "手机号要在截断前被打码，否则留下的数字片段既没拦住也没法排障");
        assertFalse(detail.contains(FAKE_KEY));
        assertFalse(detail.contains("support@example.com"));
    }

    @Test
    void mockModeMustProduceDraftWithoutTouchingClient() {
        givenOpenGate();
        properties.setMock(true);
        when(modelResolver.resolve(any(), anyInt())).thenReturn(endpoint(1, FAKE_KEY, true, 2));
        Map<String, Object> payload = replenishmentPayload();
        payload.put("netDemandQty", "120");

        AiCallResult result = gateway.call(AiCallRequest.builder().task(AiTaskType.REPLENISHMENT)
                .payload(payload).outputFields(Set.of("netDemandQty")).build());

        assertTrue(result.isSuccess());
        assertNotNull(result.getRationale());
        assertEquals("120", result.stringValue("netDemandQty"));
        verifyNoInteractions(aiClient);
    }

    /** 连通测试不受总闸约束，否则关闸后连配模型都不能测；探不到 json_mode 要落成「不支持」 */
    @Test
    void probeMustIgnoreGlobalSwitchAndRecordJsonRejection() {
        when(aiClient.chat(any(), any()))
                .thenReturn(AiChatResponse.ok("OK", "stop", 3, 2, 120))
                .thenReturn(AiChatResponse.fail(AiErrorCode.UPSTREAM_4XX, 400, "{\"error\":{\"message\":\"response_format unsupported\"}}", 60));

        AiProbeResult result = gateway.probe(endpoint(1, FAKE_KEY, false, 1));

        assertTrue(result.success());
        assertEquals(Boolean.FALSE, result.supportsJsonMode());
        verifyNoInteractions(switchGuard, ledger);
    }

    @Test
    void probeMustKeepJsonSupportUnknownOnTimeout() {
        when(aiClient.chat(any(), any())).thenReturn(AiChatResponse.ok("OK", "stop", 3, 2, 120))
                .thenReturn(AiChatResponse.fail(AiErrorCode.TIMEOUT, 0, "", 15000));

        AiProbeResult result = gateway.probe(endpoint(1, FAKE_KEY, false, 1));

        assertTrue(result.success());
        assertNull(result.supportsJsonMode());
    }

    /** 探针的上限要留够余量：思考模型会把小预算全花在思维链上，带围栏的 JSON 也会被截成半截，判出的「不支持」是探针的问题不是端点的 */
    @Test
    void jsonProbeMustLeaveRoomForAWholeObject() {
        when(aiClient.chat(any(), any()))
                .thenReturn(AiChatResponse.ok("OK", "stop", 3, 2, 120))
                .thenReturn(AiChatResponse.ok("{\"ok\":true}", "stop", 4, 6, 130));
        ArgumentCaptor<AiChatRequest> captor = ArgumentCaptor.forClass(AiChatRequest.class);

        AiProbeResult result = gateway.probe(endpoint(1, FAKE_KEY, false, 1));

        assertEquals(Boolean.TRUE, result.supportsJsonMode());
        verify(aiClient, times(2)).chat(any(), captor.capture());
        // 下限要高于思考模型常见的思维链开销，否则探针自己把正文吃空，判出来的失败属于探针
        assertTrue(captor.getAllValues().get(0).maxTokens() >= 512);
        assertFalse(captor.getAllValues().get(0).jsonMode());
        assertTrue(captor.getAllValues().get(1).jsonMode());
        assertTrue(captor.getAllValues().get(1).maxTokens() >= 512);
        // 探针用的是自己的短超时：模型配的 5000ms 不该出现在这里，配成 600s 更不该把测试按钮挂住
        assertEquals(20000, captor.getAllValues().get(0).timeoutMs());
        assertEquals(20000, captor.getAllValues().get(1).timeoutMs());
    }

    @Test
    void probeWithoutUrlMustFailWithoutCallingClient() {
        AiProbeResult result = gateway.probe(new AiEndpoint(9L, "测试模型", 1, "", FAKE_KEY, "gpt-test",
                false, 1, 1024, 5000, 0.2));

        assertFalse(result.success());
        assertEquals(AiErrorCode.CONN_ERROR, result.errorCode());
        verifyNoInteractions(aiClient);
    }

    @Test
    void probeOnLocalModelWithoutKeyMustNotFailAsCredentialError() {
        properties.setMock(true);

        assertTrue(gateway.probe(endpoint(0, "", false, 1)).success());
    }

    private void givenOpenGate() {
        when(switchGuard.gate(any())).thenReturn(new AiSwitchGuard.State(true, AiSwitchGuard.Reason.ON));
    }

    private AiTaskLog capturedRecord() {
        ArgumentCaptor<AiTaskLog> captor = ArgumentCaptor.forClass(AiTaskLog.class);
        verify(ledger).record(captor.capture());
        return captor.getValue();
    }

    private AiEndpoint endpoint(int endpointType, String apiKey, boolean jsonMode, int sensitivity) {
        String url = endpointType == 0
                ? "http://localhost:11434/v1/chat/completions"
                : "https://api.example.com/v1/chat/completions";
        return new AiEndpoint(9L, "测试模型 · gpt-test", endpointType, url, apiKey, "gpt-test",
                jsonMode, sensitivity, 1024, 5000, 0.2);
    }

    private Map<String, Object> replenishmentPayload() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("storeCode", "S001");
        payload.put("lookbackDays", 28);
        payload.put("rows", List.of(Map.of("productCode", "P01", "productName", "土豆", "netDemandQty", "120")));
        return payload;
    }

    private Map<String, Object> approvalPayload() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("orderKey", "PR-2026-001");
        payload.put("itemCount", 3);
        payload.put("totalQty", "120.00");
        return payload;
    }

    private Map<String, Object> bidPayload() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("inquiryKey", "IN-2026-001");
        payload.put("itemKey", "IT-2026-001");
        payload.put("rows", List.of(Map.of("supplierName", "绿源蔬菜", "priceIndex", 0.75, "supplierIndex", 1)));
        return payload;
    }
}
