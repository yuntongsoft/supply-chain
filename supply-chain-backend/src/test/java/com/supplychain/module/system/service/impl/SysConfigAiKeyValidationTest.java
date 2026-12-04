package com.supplychain.module.system.service.impl;

import com.supplychain.common.ai.AiSwitchGuard;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.system.entity.SysConfig;
import com.supplychain.module.system.mapper.SysConfigMapper;
import com.supplychain.module.system.vo.SysConfigAddVO;
import com.supplychain.module.system.vo.SysConfigUpdateVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * AI 开关的写侧。读取侧只认 '1' 与登记过的环节编码，保存时不拦就会留下
 * 「管理员以为开了、判定却按未启用走」的死配置。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@ExtendWith(MockitoExtension.class)
class SysConfigAiKeyValidationTest {

    @Mock
    private SysConfigMapper sysConfigMapper;

    private SysConfigServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new SysConfigServiceImpl(sysConfigMapper, new AiSwitchGuard(sysConfigMapper));
    }

    @Test
    void globalSwitchMustAcceptOnlyZeroAndOne() {
        allowInsert();

        assertDoesNotThrow(() -> service.save(add(AiSwitchGuard.KEY_GLOBAL, "1")));
        assertDoesNotThrow(() -> service.save(add(AiSwitchGuard.KEY_GLOBAL, "0")));
    }

    @Test
    void globalSwitchMustRejectValuesTheReaderWouldTreatAsOff() {
        stubKeyUnused();

        for (String value : new String[]{"true", "TRUE", "2", "", " "}) {
            BusinessException error = assertThrows(BusinessException.class,
                    () -> service.save(add(AiSwitchGuard.KEY_GLOBAL, value)), value);
            assertTrue(error.getMessage().contains("0"));
        }
        verify(sysConfigMapper, never()).insert(any(SysConfig.class));
    }

    @Test
    void tightenListMustRejectPureRuleAndUnknownTasks() {
        stubKeyUnused();

        // 纯规则环节根本没有模型调用，写进收紧串就是静默无效
        BusinessException ruleOnly = assertThrows(BusinessException.class,
                () -> service.save(add(AiSwitchGuard.KEY_LLM_DISABLED, "replenishment,supplier_shortlist")));
        assertTrue(ruleOnly.getMessage().contains("supplier_shortlist"));

        BusinessException unknown = assertThrows(BusinessException.class,
                () -> service.save(add(AiSwitchGuard.KEY_LLM_DISABLED, "not_a_task")));
        assertTrue(unknown.getMessage().contains("not_a_task"));
    }

    @Test
    void tightenListMustAcceptLlmTasksAndBlankToClear() {
        allowInsert();

        assertDoesNotThrow(() -> service.save(add(AiSwitchGuard.KEY_LLM_DISABLED, " replenishment ,,quote_ocr")));
        assertDoesNotThrow(() -> service.save(add(AiSwitchGuard.KEY_LLM_DISABLED, "")));
    }

    @Test
    void updateMustValidateKeyResolvedFromExistingRow() {
        SysConfig existing = new SysConfig();
        existing.setId(9L);
        existing.setConfigKey(AiSwitchGuard.KEY_GLOBAL);
        existing.setConfigValue("1");
        when(sysConfigMapper.selectById(9L)).thenReturn(existing);
        SysConfigUpdateVO vo = new SysConfigUpdateVO();
        vo.setId(9L);
        vo.setConfigValue("on");

        BusinessException error = assertThrows(BusinessException.class, () -> service.update(vo));

        assertTrue(error.getMessage().contains("0"));
        verify(sysConfigMapper, never()).updateById(any(SysConfig.class));
    }

    @Test
    void otherConfigKeysMustStayUnrestricted() {
        allowInsert();
        SysConfigAddVO vo = add("replenishment_policy", "any free text");

        service.save(vo);

        verify(sysConfigMapper).insert(any(SysConfig.class));
    }

    private void stubKeyUnused() {
        when(sysConfigMapper.selectCount(any())).thenReturn(0L);
    }

    private void allowInsert() {
        stubKeyUnused();
        when(sysConfigMapper.insert(any(SysConfig.class))).thenReturn(1);
    }

    private SysConfigAddVO add(String key, String value) {
        SysConfigAddVO vo = new SysConfigAddVO();
        vo.setConfigKey(key);
        vo.setConfigValue(value);
        vo.setConfigName(key);
        vo.setConfigGroup("ai");
        return vo;
    }
}
