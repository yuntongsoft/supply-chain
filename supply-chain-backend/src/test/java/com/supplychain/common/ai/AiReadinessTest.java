package com.supplychain.common.ai;

import com.supplychain.module.system.entity.AiModel;
import com.supplychain.module.system.entity.SysConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 就绪判定是配置页与三端入口共用的唯一口径，因此码的分支必须齐全：
 * 同样是「没出建议」，开总闸、补模型、配环境变量是三种完全不同的处置。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@ExtendWith(MockitoExtension.class)
class AiReadinessTest {

    @Mock
    private AiSwitchGuard switchGuard;
    @Mock
    private AiModelResolver modelResolver;
    @Mock
    private AiCredentialCipher credentialCipher;

    @Test
    void ruleOnlyTaskStaysReadyWhenSwitchIsOff() {
        AiReadiness readiness = new AiReadiness(switchGuard, modelResolver, credentialCipher);

        Map<AiTaskType, AiReadiness.State> result = readiness.evaluate(
                List.of(AiTaskType.SUPPLIER_SHORTLIST, AiTaskType.STOCKTAKE_HINT), List.of(), off());

        assertTrue(result.get(AiTaskType.SUPPLIER_SHORTLIST).ready());
        assertEquals(AiReadiness.Code.RULE_ONLY, result.get(AiTaskType.SUPPLIER_SHORTLIST).code());
        assertTrue(result.get(AiTaskType.STOCKTAKE_HINT).ready());
    }

    @Test
    void offSwitchMustReportDisabledWithReason() {
        AiReadiness.State state = new AiReadiness(switchGuard, modelResolver, credentialCipher)
                .evaluate(List.of(AiTaskType.REPLENISHMENT), List.of(), off())
                .get(AiTaskType.REPLENISHMENT);

        assertFalse(state.ready());
        assertEquals(AiReadiness.Code.AI_DISABLED, state.code());
        assertTrue(state.message().contains("关闭"));
    }

    @Test
    void taskLevelSwitchMustMapToItsOwnCode() {
        AiSwitchGuard.Snapshot snapshot = on("replenishment");

        AiReadiness.State state = new AiReadiness(switchGuard, modelResolver, credentialCipher)
                .evaluate(List.of(AiTaskType.REPLENISHMENT), List.of(), snapshot)
                .get(AiTaskType.REPLENISHMENT);

        assertEquals(AiReadiness.Code.TASK_DISABLED, state.code());
        assertFalse(state.ready());
    }

    /** 口令缺失时所有模型都解不出密钥，报「无可用模型」会把管理员引去重复配模型 */
    @Test
    void missingCredentialKeyMustNotBeReportedAsNoModel() {
        when(credentialCipher.isAvailable()).thenReturn(false);

        AiReadiness.State state = new AiReadiness(switchGuard, modelResolver, credentialCipher)
                .evaluate(List.of(AiTaskType.REPLENISHMENT), List.of(model(2, "chat", 1)), on(null))
                .get(AiTaskType.REPLENISHMENT);

        assertEquals(AiReadiness.Code.CREDENTIAL, state.code());
        assertTrue(state.message().contains("AI_CREDENTIAL_KEY"));
    }

    @Test
    void emptyModelListMustSayThereIsNoModelYet() {
        when(credentialCipher.isAvailable()).thenReturn(true);
        when(modelResolver.hasCapableModel(List.of(), AiTaskType.REPLENISHMENT)).thenReturn(false);

        AiReadiness.State state = new AiReadiness(switchGuard, modelResolver, credentialCipher)
                .evaluate(List.of(AiTaskType.REPLENISHMENT), List.of(), on(null))
                .get(AiTaskType.REPLENISHMENT);

        assertEquals(AiReadiness.Code.NO_MODEL, state.code());
        assertTrue(state.message().contains("添加"));
    }

    /** 有模型但能力位不够时要说清缺哪一项，否则管理员只会反复点同一个模型 */
    @Test
    void incapableModelListMustSayWhatIsMissing() {
        List<AiModel> models = List.of(model(1, "chat", 0));
        when(credentialCipher.isAvailable()).thenReturn(true);
        when(modelResolver.hasCapableModel(models, AiTaskType.BID_EVALUATION)).thenReturn(false);

        AiReadiness.State state = new AiReadiness(switchGuard, modelResolver, credentialCipher)
                .evaluate(List.of(AiTaskType.BID_EVALUATION), models, on(null))
                .get(AiTaskType.BID_EVALUATION);

        assertEquals(AiReadiness.Code.NO_MODEL, state.code());
        assertTrue(state.message().contains("JSON"));
        assertTrue(state.message().contains("S2"));
    }

    @Test
    void readyTaskMustCarryNoBlockMessage() {
        List<AiModel> models = List.of(model(2, "chat", 1));
        when(credentialCipher.isAvailable()).thenReturn(true);
        when(modelResolver.hasCapableModel(models, AiTaskType.REPLENISHMENT)).thenReturn(true);

        AiReadiness.State state = new AiReadiness(switchGuard, modelResolver, credentialCipher)
                .evaluate(List.of(AiTaskType.REPLENISHMENT), models, on(null))
                .get(AiTaskType.REPLENISHMENT);

        assertTrue(state.ready());
        assertEquals(AiReadiness.Code.READY, state.code());
        assertNull(state.message());
    }

    /** 单环节判定要复用同一套规则，否则配置页与业务入口会给出两种结论 */
    @Test
    void singleTaskEvaluateMustReuseTheSameSnapshot() {
        AiSwitchGuard.Snapshot snapshot = on(null);
        when(switchGuard.snapshot()).thenReturn(snapshot);

        AiReadiness.State state = new AiReadiness(switchGuard, modelResolver, credentialCipher)
                .evaluate(AiTaskType.SUPPLIER_SHORTLIST, List.of());

        assertTrue(state.ready());
        verify(switchGuard).snapshot();
    }

    private AiSwitchGuard.Snapshot off() {
        return snapshot(Map.of(AiSwitchGuard.KEY_GLOBAL, row(AiSwitchGuard.KEY_GLOBAL, "0", "0")));
    }

    private AiSwitchGuard.Snapshot on(String disabledTasks) {
        Map<String, SysConfig> rows = new LinkedHashMap<>();
        rows.put(AiSwitchGuard.KEY_GLOBAL, row(AiSwitchGuard.KEY_GLOBAL, "1", "0"));
        if (disabledTasks != null) {
            rows.put(AiSwitchGuard.KEY_LLM_DISABLED, row(AiSwitchGuard.KEY_LLM_DISABLED, disabledTasks, "0"));
        }
        return snapshot(rows);
    }

    private AiSwitchGuard.Snapshot snapshot(Map<String, SysConfig> rows) {
        return new AiSwitchGuard.Snapshot(rows);
    }

    private SysConfig row(String key, String value, String status) {
        SysConfig config = new SysConfig();
        config.setConfigKey(key);
        config.setConfigValue(value);
        config.setStatus(status);
        return config;
    }

    private AiModel model(int sensitivityLevel, String capability, int supportsJsonMode) {
        AiModel model = new AiModel();
        model.setSensitivityLevel(sensitivityLevel);
        model.setCapability(capability);
        model.setSupportsJsonMode(supportsJsonMode);
        return model;
    }
}
