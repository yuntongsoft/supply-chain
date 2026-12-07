package com.supplychain.common.ai;

import com.supplychain.common.config.AiProperties;
import com.supplychain.module.system.entity.AiModel;
import com.supplychain.module.system.mapper.AiModelMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 缺项成因与选模条件必须同源：条件改了而成因还停在上一版说法，页面上那句提示就成了误导。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
class AiModelResolverTest {

    private final AiModelResolver resolver = new AiModelResolver(
            mock(AiModelMapper.class), mock(AiCredentialCipher.class), new AiProperties());

    /** 报价识别同时要视觉、JSON 与 S2，一项都不满足时要一次说全，不能让管理员改一样测一次 */
    @Test
    void gapMustListEveryMissingRequirementAtOnce() {
        String gap = resolver.missingRequirement(model(1, "chat", 0), AiTaskType.QUOTE_OCR);

        assertTrue(gap.contains("S1"));
        assertTrue(gap.contains("S2"));
        assertTrue(gap.contains("视觉"));
        assertTrue(gap.contains("JSON"));
    }

    @Test
    void capableModelMustReportNoGap() {
        assertNull(resolver.missingRequirement(model(2, "chat,vision", 1), AiTaskType.QUOTE_OCR));
    }

    /** 不要求视觉的环节不能把「没有视觉」算成缺项，否则文本模型永远看着像不合格 */
    @Test
    void textTaskMustNotRequireVision() {
        String gap = resolver.missingRequirement(model(2, "chat", 0), AiTaskType.BID_EVALUATION);

        assertTrue(gap.contains("JSON"));
        assertFalse(gap.contains("视觉"));
    }

    /**
     * ai_model 读不到（老库没跑迁移、表被误删）要判成「没有可用模型」：
     * 询价、收货这些业务动作不能因为选模失败而整笔回滚，也不能把堆栈抛到前端
     */
    @Test
    void missingTableMustDegradeToNoModel() {
        AiModelMapper mapper = mock(AiModelMapper.class);
        when(mapper.selectList(any()))
                .thenThrow(new RuntimeException("Table 'gitee_supply_chain.ai_model' doesn't exist"));
        AiModelResolver failing = new AiModelResolver(mapper, mock(AiCredentialCipher.class), new AiProperties());

        assertNull(failing.resolve(AiTaskType.BID_EVALUATION, 2));
        assertTrue(failing.listEnabled().isEmpty());
    }

    /**
     * 过滤要发生在 resolve 里：默认标记优先只决定顺序，不能让 S1 的文本模型顶下需要视觉的环节
     */
    @Test
    void resolveMustSkipModelThatCannotCarryTheTask() {
        AiModelMapper mapper = mock(AiModelMapper.class);
        when(mapper.selectList(any())).thenReturn(List.of(
                resolvableModel(1L, 1, "chat"), resolvableModel(2L, 2, "chat,vision")));

        AiEndpoint endpoint = new AiModelResolver(mapper, mock(AiCredentialCipher.class), new AiProperties())
                .resolve(AiTaskType.QUOTE_OCR, 2);

        assertEquals(2L, endpoint.modelId().longValue());
        assertTrue(endpoint.supportsJsonMode());
    }

    /**
     * 展示名照抄模型标识是最常见录法，此时落 ai_task_log.model 的串不能重复一遍；
     * 手动改过展示名的要保留标识，否则模型行改名后认不出当时调的是哪个模型
     */
    @Test
    void displayNameMustNotDuplicateTheModelId() {
        AiModel same = resolvableModel(1L, 1, "chat");
        same.setModelName("deepseek-flash");
        same.setModelId("deepseek-flash");
        assertEquals("deepseek-flash", resolveSingle(same).displayName());

        AiModel renamed = resolvableModel(2L, 1, "chat");
        renamed.setModelName("本地主力");
        renamed.setModelId("qwen2.5:14b");
        assertEquals("本地主力 · qwen2.5:14b", resolveSingle(renamed).displayName());
    }

    private AiEndpoint resolveSingle(AiModel model) {
        AiModelMapper mapper = mock(AiModelMapper.class);
        when(mapper.selectList(any())).thenReturn(List.of(model));
        return new AiModelResolver(mapper, mock(AiCredentialCipher.class), new AiProperties())
                .resolve(AiTaskType.BID_EVALUATION, 1);
    }

    /** resolve 末了要把基址解析成对话端点，地址为空是抛异常而不是返回 null，所以选模用例要给全 */
    private AiModel resolvableModel(long id, int sensitivityLevel, String capability) {
        AiModel model = model(sensitivityLevel, capability, 1);
        model.setId(id);
        model.setBaseUrl("http://127.0.0.1:11434/v1");
        return model;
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
