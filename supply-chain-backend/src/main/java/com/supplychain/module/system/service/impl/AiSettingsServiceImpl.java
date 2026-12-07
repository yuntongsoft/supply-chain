package com.supplychain.module.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.ai.AiCredentialCipher;
import com.supplychain.common.ai.AiEnd;
import com.supplychain.common.ai.AiModelResolver;
import com.supplychain.common.ai.AiReadiness;
import com.supplychain.common.ai.AiSwitchGuard;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.system.dto.AiEntranceDTO;
import com.supplychain.module.system.dto.AiSettingsDTO;
import com.supplychain.module.system.dto.AiTaskStateDTO;
import com.supplychain.module.system.entity.AiModel;
import com.supplychain.module.system.entity.SysConfig;
import com.supplychain.module.system.mapper.SysConfigMapper;
import com.supplychain.module.system.service.AiSettingsService;
import com.supplychain.module.system.vo.AiSettingsSaveVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * AI 状态查询与开关写入。判定只发生在 AiSwitchGuard 与 AiReadiness，本类按端裁剪并组装出参——
 * 三端结论必须来自同一个方法，否则就会出现「管理页显示已开启、业务页的 AI 入口不出现」。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiSettingsServiceImpl implements AiSettingsService {

    /** 参数行缺失时补建用的元数据，与基座迁移脚本的第 3 节保持一致 */
    private static final String CONFIG_GROUP = "system";
    private static final String GLOBAL_NAME = "AI 起草总开关";
    private static final String GLOBAL_REMARK = "唯一开闸：1-开启 0-关闭。关闭后不发起任何模型调用，已生成的草稿保留不删";
    private static final String TASKS_NAME = "AI 环节级关闭清单";
    private static final String TASKS_REMARK = "逗号分隔 task_type，只能在总闸之上收紧；纯规则环节写进来会被保存拒绝";

    private final AiSwitchGuard switchGuard;
    private final AiReadiness readiness;
    private final AiModelResolver modelResolver;
    private final AiCredentialCipher credentialCipher;
    private final SysConfigMapper sysConfigMapper;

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

    /**
     * 两个键一次写：分开保存会出现总闸已开、环节串保存失败后库里留着半套状态。
     * 保存后立即回读，页面拿到的就是判定链下一秒会读到的东西。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AiSettingsDTO saveSettings(AiSettingsSaveVO vo) {
        String disabledTasks = normalizeDisabledTasks(vo.getLlmDisabledTasks());
        writeKey(AiSwitchGuard.KEY_GLOBAL, vo.getEnabled(), GLOBAL_NAME, GLOBAL_REMARK);
        writeKey(AiSwitchGuard.KEY_LLM_DISABLED, disabledTasks, TASKS_NAME, TASKS_REMARK);
        log.info("[AI开关] 总闸={}，环节级关闭={}", vo.getEnabled(), disabledTasks);
        return settings();
    }

    /**
     * 纯规则环节与未登记的编码都在这里挡掉：允许存进去就是一个「界面能勾、判定不读」的假开关。
     */
    private String normalizeDisabledTasks(List<String> tasks) {
        if (tasks == null || tasks.isEmpty()) {
            return "";
        }
        List<String> codes = tasks.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(code -> !code.isEmpty())
                .distinct()
                .toList();
        Set<String> illegal = switchGuard.unknownOrRuleOnlyTasks(String.join(",", codes));
        if (!illegal.isEmpty()) {
            throw new BusinessException("环节级开关只能作用于会调用模型的环节，以下不合法："
                    + illegal.stream().map(this::describe).collect(Collectors.joining("、")));
        }
        return String.join(",", codes);
    }

    /** 页面上的环节是中文名，报错回显编码等于让管理员去查编码表 */
    private String describe(String code) {
        AiTaskType task = AiTaskType.of(code);
        return task == null ? code : task.getLabel() + "(" + code + ")";
    }

    /**
     * 参数行被禁用时判定按「未启用」走，只写值会让页面显示已开启、服务端仍不调用模型，
     * 所以写值同时把该行恢复启用；行缺失则按迁移脚本的口径补建。
     */
    private void writeKey(String configKey, String configValue, String configName, String remark) {
        SysConfig row = sysConfigMapper.selectOne(new LambdaQueryWrapper<SysConfig>()
                .eq(SysConfig::getConfigKey, configKey)
                .orderByAsc(SysConfig::getId)
                .last("LIMIT 1"));
        if (row == null) {
            SysConfig config = new SysConfig();
            config.setConfigKey(configKey);
            config.setConfigValue(configValue);
            config.setConfigName(configName);
            config.setConfigGroup(CONFIG_GROUP);
            config.setIsSystem("1");
            config.setRemark(remark);
            config.setStatus(StatusEnum.CommontStatus.ENABLED.getValue());
            sysConfigMapper.insert(config);
            return;
        }
        row.setConfigValue(configValue);
        row.setStatus(StatusEnum.CommontStatus.ENABLED.getValue());
        sysConfigMapper.updateById(row);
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
                .riskLevel(task.getRisk().name())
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
