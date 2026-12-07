package com.supplychain.common.ai;

import com.supplychain.module.system.entity.SysConfig;
import com.supplychain.module.system.mapper.SysConfigMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 唯一开闸的读取点：判定必须 fail-closed，且表读不到时不能把业务动作带崩。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@ExtendWith(MockitoExtension.class)
class AiSwitchGuardTest {

    @Mock
    private SysConfigMapper sysConfigMapper;

    @Test
    void missingRowMustReadAsDisabled() {
        when(sysConfigMapper.selectList(any())).thenReturn(List.of());

        AiSwitchGuard.Snapshot snapshot = new AiSwitchGuard(sysConfigMapper).snapshot();

        assertEquals(AiSwitchGuard.Reason.ROW_MISSING, snapshot.global().reason());
        assertFalse(snapshot.gate(AiTaskType.REPLENISHMENT).enabled());
    }

    /** 行在但被禁用与行被删掉是两种现场，排障时要能分开 */
    @Test
    void disabledRowMustReadAsDisabled() {
        when(sysConfigMapper.selectList(any()))
                .thenReturn(List.of(row(AiSwitchGuard.KEY_GLOBAL, "1", "1")));

        assertEquals(AiSwitchGuard.Reason.ROW_DISABLED,
                new AiSwitchGuard(sysConfigMapper).snapshot().global().reason());
    }

    @Test
    void valueOtherThanOneMustReadAsDisabled() {
        when(sysConfigMapper.selectList(any()))
                .thenReturn(List.of(row(AiSwitchGuard.KEY_GLOBAL, "0", "0"),
                        row(AiSwitchGuard.KEY_LLM_DISABLED, "", "0")));

        assertEquals(AiSwitchGuard.Reason.VALUE_OFF,
                new AiSwitchGuard(sysConfigMapper).snapshot().global().reason());
    }

    /** 老库没跑迁移时 sys_config 查不到会抛异常，这里必须平静地判未启用 */
    @Test
    void unreadableConfigTableMustDegradeInsteadOfThrowing() {
        when(sysConfigMapper.selectList(any())).thenThrow(new RuntimeException("Table 'sys_config' doesn't exist"));

        AiSwitchGuard.Snapshot snapshot = new AiSwitchGuard(sysConfigMapper).snapshot();

        assertEquals(AiSwitchGuard.Reason.TABLE_MISSING, snapshot.global().reason());
        assertFalse(snapshot.gate(AiTaskType.REPLENISHMENT).enabled());
        assertTrue(snapshot.disabledTasks().isEmpty());
    }

    @Test
    void onlyValueOneWithEnabledRowOpensTheGate() {
        givenRows(row(AiSwitchGuard.KEY_GLOBAL, "1", "0"));

        AiSwitchGuard.Snapshot snapshot = new AiSwitchGuard(sysConfigMapper).snapshot();

        assertTrue(snapshot.global().enabled());
        assertTrue(snapshot.gate(AiTaskType.REPLENISHMENT).enabled());
    }

    /** 环节级键只能收紧不能反向放开，命中后原因要落在环节上而不是总闸 */
    @Test
    void taskLevelKeyOnlyTightens() {
        givenRows(row(AiSwitchGuard.KEY_GLOBAL, "1", "0"),
                row(AiSwitchGuard.KEY_LLM_DISABLED, " replenishment ,,quote_ocr", "0"));

        AiSwitchGuard.Snapshot snapshot = new AiSwitchGuard(sysConfigMapper).snapshot();

        assertEquals(AiSwitchGuard.Reason.TASK_DISABLED, snapshot.gate(AiTaskType.REPLENISHMENT).reason());
        assertTrue(snapshot.gate(AiTaskType.APPROVAL_RISK).enabled());
        assertEquals(2, snapshot.disabledTasks().size());
        assertTrue(snapshot.disabledTasks().contains("quote_ocr"));
    }

    @Test
    void disabledTaskRowMustBeIgnoredWhenItselfDisabled() {
        givenRows(row(AiSwitchGuard.KEY_GLOBAL, "1", "0"),
                row(AiSwitchGuard.KEY_LLM_DISABLED, "replenishment", "1"));

        assertTrue(new AiSwitchGuard(sysConfigMapper).snapshot()
                .gate(AiTaskType.REPLENISHMENT).enabled());
    }

    /** 总闸关闭时不发起任何模型调用，收紧串里的环节不能反过来把自己的闸打开 */
    @Test
    void globalOffMustWinOverTaskList() {
        givenRows(row(AiSwitchGuard.KEY_GLOBAL, "0", "0"),
                row(AiSwitchGuard.KEY_LLM_DISABLED, "replenishment", "0"));

        AiSwitchGuard.Snapshot snapshot = new AiSwitchGuard(sysConfigMapper).snapshot();

        assertEquals(AiSwitchGuard.Reason.VALUE_OFF, snapshot.gate(AiTaskType.REPLENISHMENT).reason());
        assertEquals(AiSwitchGuard.Reason.VALUE_OFF, snapshot.gate(AiTaskType.APPROVAL_RISK).reason());
    }

    /** 纯规则环节的产出来自既有业务算法，关掉 AI 不能顺手关掉业务功能 */
    @Test
    void ruleOnlyTaskIsNeverLlmEnabledButStaysVisible() {
        givenRows(row(AiSwitchGuard.KEY_GLOBAL, "1", "0"));

        AiSwitchGuard.Snapshot snapshot = new AiSwitchGuard(sysConfigMapper).snapshot();

        assertEquals(AiSwitchGuard.Reason.RULE_ONLY_TASK, snapshot.gate(AiTaskType.SUPPLIER_SHORTLIST).reason());
        assertTrue(snapshot.gate(AiTaskType.SUPPLIER_SHORTLIST).message().contains("纯规则"));
    }

    /** entrances 逐环节判定，一次快照只能有一条 SELECT，否则成本随环节数线性上涨 */
    @Test
    void snapshotReadsConfigOnceForAllTasks() {
        givenRows(row(AiSwitchGuard.KEY_GLOBAL, "1", "0"),
                row(AiSwitchGuard.KEY_LLM_DISABLED, "replenishment", "0"));

        AiSwitchGuard.Snapshot snapshot = new AiSwitchGuard(sysConfigMapper).snapshot();
        for (AiTaskType task : AiTaskType.values()) {
            snapshot.gate(task);
        }

        verify(sysConfigMapper, times(1)).selectList(any());
        assertFalse(snapshot.gate(AiTaskType.REPLENISHMENT).enabled());
        assertTrue(snapshot.gate(AiTaskType.BID_EVALUATION).enabled());
    }

    /** 纯规则环节没有模型可关，写进收紧串就是配置错误，保存时必须被拒 */
    @Test
    void ruleOnlyAndUnknownCodesMustBeRejectedOnSave() {
        AiSwitchGuard guard = new AiSwitchGuard(sysConfigMapper);

        assertEquals(3, guard.unknownOrRuleOnlyTasks("supplier_shortlist,replenishment,not_a_task,stocktake_hint").size());
        assertTrue(guard.unknownOrRuleOnlyTasks("replenishment,report_qa").isEmpty());
    }

    @Test
    void emptyAndBlankCsvMustParseToNoTask() {
        assertTrue(new AiSwitchGuard(sysConfigMapper).unknownOrRuleOnlyTasks(null).isEmpty());
        assertTrue(new AiSwitchGuard(sysConfigMapper).unknownOrRuleOnlyTasks("  ,, ").isEmpty());
    }

    private void givenRows(SysConfig... rows) {
        when(sysConfigMapper.selectList(any())).thenReturn(List.of(rows));
    }

    private SysConfig row(String key, String value, String status) {
        SysConfig config = new SysConfig();
        config.setConfigKey(key);
        config.setConfigValue(value);
        config.setStatus(status);
        return config;
    }
}
