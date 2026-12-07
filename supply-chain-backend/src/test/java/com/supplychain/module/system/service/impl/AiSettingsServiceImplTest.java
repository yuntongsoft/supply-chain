package com.supplychain.module.system.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.supplychain.common.ai.AiCredentialCipher;
import com.supplychain.common.ai.AiEnd;
import com.supplychain.common.ai.AiModelResolver;
import com.supplychain.common.ai.AiReadiness;
import com.supplychain.common.ai.AiSwitchGuard;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.system.dto.AiEntranceDTO;
import com.supplychain.module.system.dto.AiSettingsDTO;
import com.supplychain.module.system.dto.AiTaskStateDTO;
import com.supplychain.module.system.entity.AiModel;
import com.supplychain.module.system.entity.SysConfig;
import com.supplychain.module.system.mapper.SysConfigMapper;
import com.supplychain.module.system.vo.AiSettingsSaveVO;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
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
    /** 成因句要由真实选模条件算出来：桩出来的措辞测不到管理员在页面上看到的那句话 */
    private final AiModelResolver modelResolver = mock(AiModelResolver.class, CALLS_REAL_METHODS);
    @Mock
    private AiCredentialCipher credentialCipher;

    /** 保存链路要读 LambdaUpdate/LambdaQuery 生成的片段，列名解析依赖实体列缓存 */
    @BeforeAll
    static void installColumnCache() {
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), ""), SysConfig.class));
    }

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

    /**
     * 风险位随 entrances 下发：定标的强制差异确认在前端做，只放在挂 system:ai:view 的配置接口里，
     * 没有配置权限的采购员那一侧就只能把等级写死在页面里，成了第二份真相。
     */
    @Test
    void entrancesMustCarryTheRegisteredRiskLevel() {
        AiSettingsServiceImpl service = service(true, Set.of(), List.of());

        for (AiEnd end : List.of(AiEnd.ADMIN, AiEnd.STORE, AiEnd.SUPPLIER)) {
            for (AiTaskStateDTO state : service.entrances(end).getTasks()) {
                assertEquals(AiTaskType.of(state.getCode()).getRisk().name(), state.getRiskLevel(),
                        end.getCode() + " 的 " + state.getCode() + " 风险位与登记表不一致");
            }
        }

        assertEquals("HIGH", find(service.entrances(AiEnd.ADMIN).getTasks(), "bid_evaluation").getRiskLevel(),
                "定标改成非高风险时，前端的强制差异确认要跟着一起改，这条要一起失败");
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
        lenient().doAnswer(invocation -> capableTasks.contains(invocation.getArgument(1)))
                .when(modelResolver).hasCapableModel(any(), any());
        return service;
    }

    private AiSettingsServiceImpl service(Map<String, SysConfig> rows, List<AiModel> models) {
        when(switchGuard.snapshot()).thenReturn(new AiSwitchGuard.Snapshot(rows));
        doReturn(models).when(modelResolver).listEnabled();
        return new AiSettingsServiceImpl(switchGuard,
                new AiReadiness(modelResolver, credentialCipher), modelResolver, credentialCipher,
                mock(SysConfigMapper.class));
    }

    @Test
    void saveMustWriteBothKeysAndBeReadableByNextJudgement() {
        SysConfigMapper mapper = mock(SysConfigMapper.class);
        SysConfig global = row(AiSwitchGuard.KEY_GLOBAL, "0", "0");
        SysConfig tasks = row(AiSwitchGuard.KEY_LLM_DISABLED, "", "0");
        List<SysConfig> rows = new ArrayList<>(List.of(global, tasks));
        AiSettingsServiceImpl service = saveService(mapper, rows);

        AiSettingsDTO dto = service.saveSettings(save("1", List.of("replenishment")));

        assertEquals("1", global.getConfigValue());
        assertEquals("replenishment", tasks.getConfigValue());
        assertTrue(dto.getEnabled());
        assertEquals(List.of("replenishment"), dto.getLlmDisabledTasks());
        assertEquals("AI_DISABLED", find(service.saveSettings(save("0", List.of())).getTasks(),
                "replenishment").getReason());
    }

    /**
     * 参数行缺失时补建而不是「保存成功但库里没这行」——出厂假开关就是这么来的
     */
    @Test
    void saveMustCreateMissingParamRows() {
        SysConfigMapper mapper = mock(SysConfigMapper.class);
        List<SysConfig> rows = new ArrayList<>();
        AiSettingsServiceImpl service = saveService(mapper, rows);
        when(mapper.insert(any(SysConfig.class))).thenAnswer(invocation -> {
            rows.add(invocation.getArgument(0));
            return 1;
        });

        AiSettingsDTO dto = service.saveSettings(save("1", List.of("report_qa")));

        ArgumentCaptor<SysConfig> inserted = ArgumentCaptor.forClass(SysConfig.class);
        verify(mapper, times(2)).insert(inserted.capture());
        SysConfig global = inserted.getAllValues().get(0);
        assertEquals(AiSwitchGuard.KEY_GLOBAL, global.getConfigKey());
        assertEquals("system", global.getConfigGroup());
        assertEquals("0", global.getStatus());
        assertTrue(dto.getEnabled());
        assertEquals(List.of("report_qa"), dto.getLlmDisabledTasks());
    }

    /**
     * 参数行被禁用时判定按未启用走，只写值会让页面显示已开启而服务端不调用模型，所以写值同时恢复该行
     */
    @Test
    void saveMustReEnableDisabledRow() {
        SysConfigMapper mapper = mock(SysConfigMapper.class);
        SysConfig global = row(AiSwitchGuard.KEY_GLOBAL, "0", "1");
        List<SysConfig> rows = new ArrayList<>(List.of(global, row(AiSwitchGuard.KEY_LLM_DISABLED, "", "0")));
        AiSettingsServiceImpl service = saveService(mapper, rows);

        assertFalse(service.settings().getEnabled());
        assertTrue(service.saveSettings(save("1", List.of())).getEnabled());
        assertEquals("0", global.getStatus());
    }

    @Test
    void saveMustRejectRuleOnlyAndUnknownTasks() {
        SysConfigMapper mapper = mock(SysConfigMapper.class);
        List<SysConfig> rows = new ArrayList<>(List.of(row(AiSwitchGuard.KEY_GLOBAL, "0", "0"),
                row(AiSwitchGuard.KEY_LLM_DISABLED, "", "0")));
        AiSettingsServiceImpl service = saveService(mapper, rows);

        BusinessException ruleOnly = assertThrows(BusinessException.class,
                () -> service.saveSettings(save("1", List.of("store_allocation"))));
        assertTrue(ruleOnly.getMessage().contains("门店分配"));
        assertThrows(BusinessException.class, () -> service.saveSettings(save("1", List.of("not_a_task"))));

        verify(mapper, never()).updateById(any(SysConfig.class));
        verify(mapper, never()).insert(any(SysConfig.class));
        assertEquals("0", rows.get(0).getConfigValue());
    }

    /** 保存链路用真的 AiSwitchGuard：断言的是「写进去的值判定链读得到」，mock 掉判定就测不出这一层 */
    private AiSettingsServiceImpl saveService(SysConfigMapper mapper, List<SysConfig> rows) {
        lenient().when(mapper.selectList(any())).thenReturn(rows);
        lenient().when(mapper.selectOne(any())).thenAnswer(invocation -> matchByKey(rows, invocation));
        lenient().when(credentialCipher.isAvailable()).thenReturn(true);
        lenient().doReturn(List.of()).when(modelResolver).listEnabled();
        AiSwitchGuard guard = new AiSwitchGuard(mapper);
        return new AiSettingsServiceImpl(guard, new AiReadiness(modelResolver, credentialCipher),
                modelResolver, credentialCipher, mapper);
    }

    private SysConfig matchByKey(List<SysConfig> rows, InvocationOnMock invocation) {
        LambdaQueryWrapper<SysConfig> wrapper = invocation.getArgument(0);
        // eq 的条件值是惰性登记进 paramNameValuePairs 的，不先取一次 SQL 片段就读不到
        wrapper.getSqlSegment();
        Object key = wrapper.getParamNameValuePairs().values().iterator().next();
        return rows.stream().filter(row -> key.equals(row.getConfigKey())).findFirst().orElse(null);
    }

    private AiSettingsSaveVO save(String enabled, List<String> disabledTasks) {
        AiSettingsSaveVO vo = new AiSettingsSaveVO();
        vo.setEnabled(enabled);
        vo.setLlmDisabledTasks(disabledTasks);
        return vo;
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
