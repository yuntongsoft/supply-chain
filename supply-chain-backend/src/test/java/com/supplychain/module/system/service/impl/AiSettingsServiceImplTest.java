package com.supplychain.module.system.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.supplychain.common.ai.AiCredentialCipher;
import com.supplychain.common.ai.AiEnd;
import com.supplychain.common.ai.AiModelResolver;
import com.supplychain.common.ai.AiReadiness;
import com.supplychain.common.ai.AiSwitchGuard;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.module.system.dto.AiEntranceDTO;
import com.supplychain.module.system.dto.AiSettingsDTO;
import com.supplychain.module.system.dto.AiTaskStateDTO;
import com.supplychain.module.system.entity.AiModel;
import com.supplychain.module.system.entity.SysConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * entrances 是三端业务页唯一能看到的 AI 状态，出参形状本身就是安全边界：
 * 只给结论与码，不给模型名、地址、分级上限与调用指标。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@ExtendWith(MockitoExtension.class)
class AiSettingsServiceImplTest {

    @Mock
    private AiSwitchGuard switchGuard;
    @Mock
    private AiModelResolver modelResolver;
    @Mock
    private AiCredentialCipher credentialCipher;

    @Test
    void entrancePayloadMustNotContainAnyModelConnectionDetail() throws Exception {
        AiSettingsServiceImpl service = service(true, Set.of(AiTaskType.REPLENISHMENT),
                List.of(model("云端模型", "https://api.vendor.com/v1", 2, 1, 90, 1)));

        AiEntranceDTO dto = service.entrances(AiEnd.ADMIN);
        String json = new ObjectMapper().writeValueAsString(dto);

        assertFalse(json.contains("apiKey"));
        assertFalse(json.contains("api.vendor.com"));
        assertFalse(json.contains("云端模型"));
        assertFalse(json.contains("baseUrl"));
        assertFalse(json.contains("lastTest"));
        assertTrue(json.contains("\"ready\":true"));
    }

    @Test
    void eachEndMustSeeOnlyItsOwnTasks() {
        AiSettingsServiceImpl service = service(true, Set.of(), List.of());

        List<String> admin = codes(service.entrances(AiEnd.ADMIN));
        List<String> store = codes(service.entrances(AiEnd.STORE));
        List<String> supplier = codes(service.entrances(AiEnd.SUPPLIER));

        assertTrue(admin.contains("replenishment"));
        assertFalse(admin.contains("receipt_prefill"));
        assertTrue(store.containsAll(List.of("replenishment", "receipt_prefill", "stocktake_hint")));
        assertFalse(store.contains("report_qa"));
        assertTrue(supplier.containsAll(List.of("quote_ocr", "abnormal_reply")));
        assertFalse(supplier.contains("bid_evaluation"));
    }

    /** 成因句会提到模型的能力位与分级上限，两端只给结论 */
    @Test
    void nonAdminMessageMustStayGeneric() {
        AiSettingsServiceImpl service = service(true, Set.of(),
                List.of(model("本地模型", "http://localhost:11434/v1", 1, 0, 10, 0)));

        AiTaskStateDTO admin = find(service.settings().getTasks(), "replenishment");
        AiTaskStateDTO store = find(service.entrances(AiEnd.STORE).getTasks(), "replenishment");

        assertEquals("NO_MODEL", admin.getReason());
        assertTrue(admin.getMessage().contains("JSON"));
        assertEquals(AiReadiness.Code.NO_MODEL.getMessage(), store.getMessage());
        assertFalse(store.getMessage().contains("JSON"));
    }

    /** 纯规则环节的产出来自既有算法，关总闸不能让业务页入口一起消失 */
    @Test
    void ruleTasksRemainReadyWhenSwitchIsOff() {
        AiEntranceDTO dto = service(false, Set.of(), List.of()).entrances(AiEnd.STORE);

        assertFalse(dto.getEnabled());
        AiTaskStateDTO rule = find(dto.getTasks(), "stocktake_hint");
        assertTrue(rule.getReady());
        assertEquals("RULE_ONLY", rule.getReason());
        assertEquals("AI_DISABLED", find(dto.getTasks(), "replenishment").getReason());
        assertFalse(dto.getReady());
        assertEquals("AI_DISABLED", dto.getReason());
    }

    @Test
    void settingsMustReportTriStateReasonAndCredentialState() {
        AiSettingsServiceImpl service = service((Map<String, SysConfig>) null, List.of());

        AiSettingsDTO dto = service.settings();

        assertFalse(dto.getEnabled());
        assertEquals("TABLE_MISSING", dto.getSwitchReason());
        assertFalse(dto.getCredentialReady());
        assertEquals(0, dto.getEnabledModelCount());
        assertFalse(dto.getReady());
        assertNull(dto.getDefaultModelName());
        assertEquals(AiTaskType.values().length, dto.getTasks().size());
    }

    /** 默认模型摘要必须与选模顺序一致，否则配置页写的默认和实际被调用的不是同一条 */
    @Test
    void defaultModelSummaryMustFollowSelectionOrder() {
        AiSettingsServiceImpl service = service(null, List.of(
                model("优先级最低却没标记", "http://localhost:11434/v1", 1, 0, 1, 0),
                model("已标记默认", "http://localhost:11434/v1", 1, 0, 90, 1)));

        assertEquals("已标记默认", service.settings().getDefaultModelName());
    }

    @Test
    void defaultModelMustFallBackToPriorityOrderWithoutFlag() {
        AiSettingsServiceImpl service = service(null, List.of(
                model("慢的", "http://localhost:11434/v1", 1, 0, 90, 0),
                model("快的", "http://localhost:11434/v1", 1, 0, 10, 0)));

        assertEquals("快的", service.settings().getDefaultModelName());
    }

    /** 一次 entrances 只允许两条 SELECT，否则每个业务页加载都要重读参数与模型表 */
    @Test
    void entrancesMustReadConfigAndModelsOnce() {
        AiSettingsServiceImpl service = service(null, List.of());

        service.entrances(AiEnd.ADMIN);

        verify(switchGuard, times(1)).snapshot();
        verify(modelResolver, times(1)).listEnabled();
    }

    private AiSettingsServiceImpl service(Boolean switchOn, Set<AiTaskType> capableTasks, List<AiModel> models) {
        Map<String, SysConfig> rows = new LinkedHashMap<>();
        if (switchOn != null) {
            rows.put(AiSwitchGuard.KEY_GLOBAL, row(AiSwitchGuard.KEY_GLOBAL, switchOn ? "1" : "0", "0"));
        }
        AiSettingsServiceImpl service = service(rows == null || rows.isEmpty() ? Map.of() : rows, models);
        lenient().when(credentialCipher.isAvailable()).thenReturn(true);
        lenient().when(modelResolver.hasCapableModel(any(), any()))
                .thenAnswer(invocation -> capableTasks.contains(invocation.getArgument(1)));
        return service;
    }

    private AiSettingsServiceImpl service(Map<String, SysConfig> rows, List<AiModel> models) {
        when(switchGuard.snapshot()).thenReturn(new AiSwitchGuard.Snapshot(rows));
        when(modelResolver.listEnabled()).thenReturn(models);
        return new AiSettingsServiceImpl(switchGuard,
                new AiReadiness(switchGuard, modelResolver, credentialCipher), modelResolver, credentialCipher);
    }

    private List<String> codes(AiEntranceDTO dto) {
        return dto.getTasks().stream().map(AiTaskStateDTO::getCode).toList();
    }

    private AiTaskStateDTO find(List<AiTaskStateDTO> tasks, String code) {
        return tasks.stream().filter(task -> code.equals(task.getCode())).findFirst().orElseThrow();
    }

    private SysConfig row(String key, String value, String status) {
        SysConfig config = new SysConfig();
        config.setConfigKey(key);
        config.setConfigValue(value);
        config.setStatus(status);
        return config;
    }

    private AiModel model(String name, String baseUrl, int sensitivity, int supportsJsonMode,
                          int priority, int isDefault) {
        AiModel model = new AiModel();
        model.setId((long) Math.abs(name.hashCode()));
        model.setModelName(name);
        model.setBaseUrl(baseUrl);
        model.setSensitivityLevel(sensitivity);
        model.setSupportsJsonMode(supportsJsonMode);
        model.setPriority(priority);
        model.setIsDefault(isDefault);
        model.setCapability("chat");
        return model;
    }
}
