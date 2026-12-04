package com.supplychain.module.system.service.impl;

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
import com.supplychain.module.system.service.AiSettingsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * AI 状态查询实现。判定只发生在 AiSwitchGuard 与 AiReadiness，本类按端裁剪并组装出参——
 * 三端结论必须来自同一个方法，否则就会出现「管理页显示已开启、业务页的 AI 入口不出现」。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiSettingsServiceImpl implements AiSettingsService {

    private final AiSwitchGuard switchGuard;
    private final AiReadiness readiness;
    private final AiModelResolver modelResolver;
    private final AiCredentialCipher credentialCipher;

    @Override
    public AiSettingsDTO settings() {
        AiSwitchGuard.Snapshot snapshot = switchGuard.snapshot();
        AiSwitchGuard.State global = snapshot.global();
        List<AiModel> models = modelResolver.listEnabled();
        List<AiTaskStateDTO> tasks = tasks(snapshot, models, true);
        Summary summary = summarize(tasks);
        AiModel defaultModel = pickDefault(models);
        return AiSettingsDTO.builder()
                .enabled(global.enabled())
                .switchReason(global.reason().name())
                .switchMessage(global.message())
                .ready(summary.ready())
                .readyMessage(summary.message())
                .credentialReady(credentialCipher.isAvailable())
                .enabledModelCount(models.size())
                .defaultModelName(defaultModel == null ? null : defaultModel.getModelName())
                .defaultModelId(defaultModel == null ? null : defaultModel.getModelId())
                .endpointType(defaultModel == null ? null : defaultModel.getEndpointType())
                .sensitivityLevel(defaultModel == null ? null : defaultModel.getSensitivityLevel())
                .supportsJsonMode(defaultModel != null && Integer.valueOf(1).equals(defaultModel.getSupportsJsonMode()))
                .lastTestStatus(defaultModel == null ? null : defaultModel.getLastTestStatus())
                .lastTestTime(defaultModel == null ? null : defaultModel.getLastTestTime())
                .lastTestMsg(defaultModel == null ? null : defaultModel.getLastTestMsg())
                .llmDisabledTasks(new ArrayList<>(snapshot.disabledTasks()))
                .tasks(tasks)
                .build();
    }

    @Override
    public AiEntranceDTO entrances(AiEnd end) {
        AiSwitchGuard.Snapshot snapshot = switchGuard.snapshot();
        AiSwitchGuard.State global = snapshot.global();
        List<AiTaskType> visible = Arrays.stream(AiTaskType.values())
                .filter(task -> task.getEnds().contains(end))
                .toList();
        List<AiTaskStateDTO> tasks = tasks(snapshot, visible, modelResolver.listEnabled(), end == AiEnd.ADMIN);
        Summary summary = summarize(tasks);
        return AiEntranceDTO.builder()
                .end(end.getCode())
                .enabled(global.enabled())
                .ready(summary.ready())
                .reason(summary.reason())
                .tasks(tasks)
                .build();
    }

    private List<AiTaskStateDTO> tasks(AiSwitchGuard.Snapshot snapshot, List<AiModel> models, boolean detail) {
        return tasks(snapshot, Arrays.asList(AiTaskType.values()), models, detail);
    }

    private List<AiTaskStateDTO> tasks(AiSwitchGuard.Snapshot snapshot, List<AiTaskType> scope,
                                       List<AiModel> models, boolean detail) {
        Map<AiTaskType, AiReadiness.State> states = readiness.evaluate(scope, models, snapshot);
        List<AiTaskStateDTO> list = new ArrayList<>(states.size());
        states.forEach((task, state) -> list.add(AiTaskStateDTO.builder()
                .code(task.getCode())
                .label(task.getLabel())
                .llmUsable(task.isLlmUsable())
                .reason(state.code().name())
                // 门店端与供应商端只要结论不要成因：成因句会提到模型的能力位与分级上限
                .message(detail ? state.message() : state.code().getMessage())
                .ready(state.ready())
                .build()));
        return list;
    }

    /**
     * 整体就绪 = 至少一个接模型的环节可用。全环节都可用才算就绪会把「补货没放开到 S2」
     * 显示成「AI 不可用」，而现场其实只有那一个环节受影响。
     */
    private Summary summarize(List<AiTaskStateDTO> tasks) {
        List<AiTaskStateDTO> llmTasks = tasks.stream()
                .filter(task -> Boolean.TRUE.equals(task.getLlmUsable()))
                .toList();
        boolean ready = llmTasks.stream().anyMatch(task -> Boolean.TRUE.equals(task.getReady()));
        if (ready || llmTasks.isEmpty()) {
            return new Summary(ready, null, null);
        }
        AiTaskStateDTO blocked = llmTasks.get(0);
        return new Summary(false, blocked.getReason(), blocked.getMessage());
    }

    /**
     * 默认摘要按「默认标记 → priority → id」取，与 AiModelResolver 的选模顺序一致，
     * 否则配置页写的默认模型和实际被调用的模型会是两条记录。
     */
    private AiModel pickDefault(List<AiModel> models) {
        return models.stream()
                .min(Comparator
                        .comparingInt((AiModel model) -> Integer.valueOf(1).equals(model.getIsDefault()) ? 0 : 1)
                        .thenComparingInt(model -> model.getPriority() == null
                                ? Integer.MAX_VALUE : model.getPriority())
                        .thenComparing(model -> model.getId() == null ? Long.MAX_VALUE : model.getId()))
                .orElse(null);
    }

    private record Summary(boolean ready, String reason, String message) {
    }
}
