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
    private AiModelResolver modelResolver;
    @Mock
    private AiCredentialCipher credentialCipher;

    @Test
    void ruleOnlyTaskStaysReadyWhenSwitchIsOff() {
        AiReadiness readiness = new AiReadiness(modelResolver, credentialCipher);

        Map<AiTaskType, AiReadiness.State> result = readiness.evaluate(
                List.of(AiTaskType.SUPPLIER_SHORTLIST, AiTaskType.STOCKTAKE_HINT), List.of(), off());

        assertTrue(result.get(AiTaskType.SUPPLIER_SHORTLIST).ready());
        assertEquals(AiReadiness.Code.RULE_ONLY, result.get(AiTaskType.SUPPLIER_SHORTLIST).code());
        assertTrue(result.get(AiTaskType.STOCKTAKE_HINT).ready());
    }

    @Test
    void offSwitchMustReportDisabledWithReason() {
        AiReadiness.State state = new AiReadiness(modelResolver, credentialCipher)
                .evaluate(List.of(AiTaskType.REPLENISHMENT), List.of(), off())
                .get(AiTaskType.REPLENISHMENT);

        assertFalse(state.ready());
        assertEquals(AiReadiness.Code.AI_DISABLED, state.code());
        assertTrue(state.message().contains("关闭"));
    }

    @Test
    void taskLevelSwitchMustMapToItsOwnCode() {
        AiSwitchGuard.Snapshot snapshot = on("replenishment");

        AiReadiness.State state = new AiReadiness(modelResolver, credentialCipher)
                .evaluate(List.of(AiTaskType.REPLENISHMENT), List.of(), snapshot)
                .get(AiTaskType.REPLENISHMENT);

        assertEquals(AiReadiness.Code.TASK_DISABLED, state.code());
        assertFalse(state.ready());
    }

    /** 口令缺失时所有模型都解不出密钥，报「无可用模型」会把管理员引去重复配模型 */
    @Test
    void missingCredentialKeyMustNotBeReportedAsNoModel() {
        when(credentialCipher.isAvailable()).thenReturn(false);

        AiReadiness.State state = new AiReadiness(modelResolver, credentialCipher)
                .evaluate(List.of(AiTaskType.REPLENISHMENT), List.of(model(2, "chat", 1)), on(null))
                .get(AiTaskType.REPLENISHMENT);

        assertEquals(AiReadiness.Code.CREDENTIAL, state.code());
        assertTrue(state.message().contains("AI_CREDENTIAL_KEY"));
    }

    @Test
    void emptyModelListMustSayThereIsNoModelYet() {
        when(credentialCipher.isAvailable()).thenReturn(true);
        when(modelResolver.hasCapableModel(List.of(), AiTaskType.REPLENISHMENT)).thenReturn(false);

        AiReadiness.State state = new AiReadiness(modelResolver, credentialCipher)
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
        when(modelResolver.missingRequirement(models.get(0), AiTaskType.BID_EVALUATION))
                .thenReturn("上送上限 S1，本环节要 S2、JSON 输出未开启");

        AiReadiness.State state = new AiReadiness(modelResolver, credentialCipher)
                .evaluate(List.of(AiTaskType.BID_EVALUATION), models, on(null))
                .get(AiTaskType.BID_EVALUATION);

        assertEquals(AiReadiness.Code.NO_MODEL, state.code());
        // 成因要点名到模型与缺项，只复述本环节要求等于让管理员挨个模型去比
        assertTrue(state.message().contains("云端模型"));
        assertTrue(state.message().contains("JSON"));
        assertTrue(state.message().contains("S2"));
    }

    @Test
    void readyTaskMustCarryNoBlockMessage() {
        List<AiModel> models = List.of(model(2, "chat", 1));
        when(credentialCipher.isAvailable()).thenReturn(true);
        when(modelResolver.hasCapableModel(models, AiTaskType.REPLENISHMENT)).thenReturn(true);

        AiReadiness.State state = new AiReadiness(modelResolver, credentialCipher)
                .evaluate(List.of(AiTaskType.REPLENISHMENT), models, on(null))
                .get(AiTaskType.REPLENISHMENT);

        assertTrue(state.ready());
        assertEquals(AiReadiness.Code.READY, state.code());
        assertNull(state.message());
    }

    /** 批量判定必须逐条走同一段逻辑：同一个环节单独判与夹在别的环节里判，码与成因要一模一样 */
    @Test
    void batchEvaluateMustAgreeWithSingleEvaluate() {
        AiSwitchGuard.Snapshot snapshot = on("report_qa");
        AiReadiness readiness = new AiReadiness(modelResolver, credentialCipher);

        AiReadiness.State single = readiness.evaluate(AiTaskType.REPORT_QA, List.of(), snapshot);
        AiReadiness.State batch = readiness
                .evaluate(List.of(AiTaskType.APPROVAL_RISK, AiTaskType.REPORT_QA), List.of(), snapshot)
                .get(AiTaskType.REPORT_QA);

        assertEquals(AiReadiness.Code.TASK_DISABLED, single.code());
        assertEquals(single, batch);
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
        model.setModelName("云端模型");
        model.setSensitivityLevel(sensitivityLevel);
        model.setCapability(capability);
        model.setSupportsJsonMode(supportsJsonMode);
        return model;
    }
}
