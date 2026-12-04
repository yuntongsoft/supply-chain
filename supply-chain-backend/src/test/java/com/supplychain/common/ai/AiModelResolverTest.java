package com.supplychain.common.ai;

import com.supplychain.common.config.AiProperties;
import com.supplychain.module.system.entity.AiModel;
import com.supplychain.module.system.mapper.AiModelMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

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

    private AiModel model(int sensitivityLevel, String capability, int supportsJsonMode) {
        AiModel model = new AiModel();
        model.setModelName("云端模型");
        model.setSensitivityLevel(sensitivityLevel);
        model.setCapability(capability);
        model.setSupportsJsonMode(supportsJsonMode);
        return model;
    }
}
