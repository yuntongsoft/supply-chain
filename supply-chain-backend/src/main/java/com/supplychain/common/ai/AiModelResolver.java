package com.supplychain.common.ai;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.config.AiProperties;
import com.supplychain.module.system.entity.AiModel;
import com.supplychain.module.system.mapper.AiModelMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 模型选择：按能力位与数据分级过滤，默认标记优先，其次 priority。
 * 返回带明文密钥的临时对象，不缓存、不外泄给业务层。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiModelResolver {

    private static final String STATUS_ENABLED = "0";
    private static final String CAPABILITY_CHAT = "chat";
    private static final String CAPABILITY_VISION = "vision";

    private final AiModelMapper aiModelMapper;
    private final AiCredentialCipher credentialCipher;
    private final AiProperties properties;

    /**
     * @return 选中的模型连接信息，选不到返回 null，调用侧按「无可用模型」降级，不绕过脱敏硬凑
     */
    public AiEndpoint resolve(AiTaskType task, int needLevel) {
        List<AiModel> candidates;
        try {
            candidates = aiModelMapper.selectList(new LambdaQueryWrapper<AiModel>()
                    .eq(AiModel::getStatus, STATUS_ENABLED)
                    .orderByDesc(AiModel::getIsDefault)
                    .orderByAsc(AiModel::getPriority)
                    .orderByAsc(AiModel::getId));
        } catch (Exception e) {
            // ai_model 表缺失（老库未跑迁移）时判为无模型，不把业务动作带崩
            log.warn("[AI选模] 读取 ai_model 失败，按无可用模型处理: {}", e.getMessage());
            return null;
        }
        for (AiModel model : candidates) {
            if (matches(model, task, needLevel)) {
                return toEndpoint(model);
            }
        }
        return null;
    }

    /**
     * 按主键取模型，供连通测试使用（测试不受能力与分级过滤约束）
     */
    public AiEndpoint resolveById(Long id) {
        AiModel model = aiModelMapper.selectById(id);
        return model == null ? null : toEndpoint(model);
    }

    /**
     * 一批启用模型里是否有能担起本环节的：entrances 一次取模型、逐环节判定，
     * 避免每环节一条 SELECT（开关判定在业务链路上，查询次数就是它的成本上限）
     */
    public boolean hasCapableModel(List<AiModel> models, AiTaskType task) {
        for (AiModel model : models) {
            if (matches(model, task, task.getDataLevel())) {
                return true;
            }
        }
        return false;
    }

    public List<AiModel> listEnabled() {
        try {
            return aiModelMapper.selectList(new LambdaQueryWrapper<AiModel>()
                    .eq(AiModel::getStatus, STATUS_ENABLED));
        } catch (Exception e) {
            log.warn("[AI选模] 读取启用模型列表失败: {}", e.getMessage());
            return List.of();
        }
    }

    /**
     * 本模型差哪几项才能担这个环节，判定就是它的空值形态，两套说法不可能各走一路。
     *
     * @param needLevel 本次上送要求的数据分级
     * @return 缺项串；满足全部条件返回 null
     */
    public String missingRequirement(AiModel model, AiTaskType task, int needLevel) {
        List<String> gaps = new ArrayList<>(3);
        int level = model.getSensitivityLevel() == null ? 1 : model.getSensitivityLevel();
        if (level < needLevel) {
            gaps.add("上送上限 S" + level + "，本环节要 S" + needLevel);
        }
        Set<String> capability = split(model.getCapability());
        if (task.isRequireVision() && !capability.contains(CAPABILITY_VISION)) {
            gaps.add("没有视觉能力");
        }
        if (!task.isRequireVision() && !capability.contains(CAPABILITY_CHAT)) {
            gaps.add("没有文本能力");
        }
        // requireJson 的任务不退化成「发自由文本再抽 JSON」，这一位没开就不算能用
        if (task.isRequireJson() && !Integer.valueOf(1).equals(model.getSupportsJsonMode())) {
            gaps.add("JSON 输出未开启");
        }
        return gaps.isEmpty() ? null : String.join("、", gaps);
    }

    public String missingRequirement(AiModel model, AiTaskType task) {
        return missingRequirement(model, task, task.getDataLevel());
    }

    private boolean matches(AiModel model, AiTaskType task, int needLevel) {
        return missingRequirement(model, task, needLevel) == null;
    }

    private AiEndpoint toEndpoint(AiModel model) {
        String apiKey = credentialCipher.decrypt(model.getApiKeyCipher());
        int timeout = model.getTimeoutMs() == null || model.getTimeoutMs() <= 0
                ? properties.getDefaultTimeoutMs() : model.getTimeoutMs();
        return new AiEndpoint(
                model.getId(),
                displayName(model),
                model.getEndpointType(),
                AiUrlSupport.resolveChatUrl(model.getBaseUrl()),
                apiKey,
                model.getModelId(),
                Integer.valueOf(1).equals(model.getSupportsJsonMode()),
                model.getSensitivityLevel() == null ? 1 : model.getSensitivityLevel(),
                model.getMaxTokens(),
                timeout,
                model.getTemperature() == null ? null : model.getTemperature().doubleValue());
    }

    /**
     * 落 ai_task_log.model 的展示串：模型行可能被停用或改名，把实际调用的模型标识一起留下才认得出当时是谁；
     * 展示名默认照抄模型标识，两者相同时再拼一次只会得到「deepseek-flash · deepseek-flash」
     */
    private String displayName(AiModel model) {
        String name = model.getModelName();
        String id = model.getModelId();
        if (id == null || id.isBlank() || id.trim().equalsIgnoreCase(name.trim())) {
            return name;
        }
        return name + " · " + id;
    }

    private Set<String> split(String capability) {
        if (capability == null || capability.isBlank()) {
            return Set.of(CAPABILITY_CHAT);
        }
        return Arrays.stream(capability.split(","))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .collect(Collectors.toSet());
    }
}
