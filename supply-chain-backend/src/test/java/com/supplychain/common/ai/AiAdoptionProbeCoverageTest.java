package com.supplychain.common.ai;

import com.supplychain.module.inquiry.support.BidAdoptionProbe;
import com.supplychain.module.purchase.support.PurchaseDraftAdoptionProbe;
import com.supplychain.module.purchase.support.ReplenishmentAdoptionProbe;
import com.supplychain.module.supplier.support.QuoteRecognitionAdoptionProbe;
import org.junit.jupiter.api.Test;
import org.springframework.stereotype.Component;

import java.lang.reflect.Constructor;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 探针覆盖门禁：每个环节要么装了回查既成事实的探针，要么显式登记「没有可比的实际单据」。
 * 两边都没有时页面会多出一个永远为 0 的采纳率，读的人以为建议没人用——这类静默错位只有构建能抓住，
 * 所以这里钉的是实现类本身：注释掉一个 {@code @Component} 或删掉一个实现，构建即失败。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
class AiAdoptionProbeCoverageTest {

    /** 显式列出而不是从容器里扫：单元测试不启 Spring，扫不到正是这里要拦的那种漏装 */
    private static final List<Class<? extends AdoptionEvidenceProbe>> PROBES = List.of(
            ReplenishmentAdoptionProbe.class,
            PurchaseDraftAdoptionProbe.class,
            BidAdoptionProbe.class,
            QuoteRecognitionAdoptionProbe.class);

    /** 页面要读的说明句里不允许出现字段名、表名与枚举码；「AI」两个字母是产品名，不在此列 */
    private static final Pattern DEVELOPER_IDENTIFIER = Pattern.compile("[A-Za-z]{3,}|_");

    @Test
    void everyTaskIsProbedOrExplicitlyExempt() throws Exception {
        Set<AiTaskType> probed = probedTasks();
        List<String> uncovered = Arrays.stream(AiTaskType.values())
                .filter(task -> !probed.contains(task))
                .filter(task -> AdoptionExemptions.reasonOf(task) == null)
                .map(Enum::name)
                .toList();
        assertTrue(uncovered.isEmpty(),
                "这些环节既没有探针也没登记豁免，页面会给出一个恒为 0 的采纳率："
                        + String.join("、", uncovered));
    }

    @Test
    void noTaskIsBothProbedAndExempt() throws Exception {
        Set<AiTaskType> probed = probedTasks();
        List<String> doubled = AdoptionExemptions.reasons().keySet().stream()
                .filter(probed::contains)
                .map(Enum::name)
                .toList();
        assertTrue(doubled.isEmpty(),
                "同一环节既装探针又登记豁免时，页面上的「不适用」会盖掉真实回查结果："
                        + String.join("、", doubled));
    }

    @Test
    void eachProbeIsCollectedBySpringAndOwnsExactlyOneTask() throws Exception {
        Set<AiTaskType> probed = probedTasks();
        assertEquals(PROBES.size(), probed.size(), "有两个探针认领了同一个环节");
        for (Class<? extends AdoptionEvidenceProbe> type : PROBES) {
            assertTrue(type.isAnnotationPresent(Component.class),
                    type.getSimpleName() + " 缺 @Component，指标服务收不到它");
        }
    }

    @Test
    void exemptionTextsReadAsPlainTextWithoutSchemaNames() {
        assertEquals(AiTaskType.values().length - PROBES.size(), AdoptionExemptions.reasons().size(),
                "豁免登记的条数与未装探针的环节数不一致");
        for (String reason : AdoptionExemptions.reasons().values()) {
            assertFalse(DEVELOPER_IDENTIFIER.matcher(reason).find(),
                    "豁免说明会原样出现在页面上，不能带库表与枚举名：" + reason);
        }
    }

    private Set<AiTaskType> probedTasks() throws Exception {
        Set<AiTaskType> tasks = new HashSet<>();
        for (Class<? extends AdoptionEvidenceProbe> type : PROBES) {
            tasks.add(newProbe(type).task());
        }
        return tasks;
    }

    /** task() 只返回常量，不碰注入字段，因此可以空参构造后直接读 */
    private AdoptionEvidenceProbe newProbe(Class<? extends AdoptionEvidenceProbe> type) throws Exception {
        Constructor<?> constructor = type.getDeclaredConstructors()[0];
        return (AdoptionEvidenceProbe) constructor.newInstance(new Object[constructor.getParameterCount()]);
    }
}
