package com.supplychain.common.ai;

import com.supplychain.module.system.entity.AiModel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 「本环节现在到底能不能出建议」的唯一判定，管理端配置页与三端 entrances 都走这里，
 * 否则会出现页面显示已开启、业务页入口却不显示的两种结论。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Component
@RequiredArgsConstructor
public class AiReadiness {

    /** 成因句里最多点名几个模型，再多页面那一格就成清单了 */
    private static final int SHOWN_MODELS = 3;

    private final AiModelResolver modelResolver;
    private final AiCredentialCipher credentialCipher;

    /**
     * 处置动作按码分：AI_DISABLED 要管理员去开总闸，NO_MODEL 要补模型，
     * CREDENTIAL 是环境变量问题、改页面没用，三者的现场表现一样但处置完全不同。
     */
    @Getter
    public enum Code {
        READY("可调用"),
        RULE_ONLY("规则产出，不调用模型"),
        AI_DISABLED("AI 总开关未开启"),
        TASK_DISABLED("本环节已按环节关闭模型调用"),
        NO_MODEL("没有可用的 AI 模型"),
        CREDENTIAL("模型密钥口令不可用");

        private final String message;

        Code(String message) {
            this.message = message;
        }
    }

    public record State(boolean ready, Code code, String message) {

        public static State ok() {
            return new State(true, Code.READY, null);
        }

        public static State of(Code code, String message) {
            return new State(false, code, message == null ? code.getMessage() : message);
        }
    }

    /**
     * 批量判定共用一次参数快照与一份启用模型清单，entrances 每端只花两条 SELECT
     */
    public Map<AiTaskType, State> evaluate(Collection<AiTaskType> tasks, List<AiModel> enabledModels,
                                           AiSwitchGuard.Snapshot snapshot) {
        Map<AiTaskType, State> result = new LinkedHashMap<>();
        for (AiTaskType task : tasks) {
            result.put(task, evaluate(task, enabledModels, snapshot));
        }
        return result;
    }

    /**
     * 纯规则环节不受总闸约束：它的产出是既有业务算法，关掉 AI 等于用 AI 开关关掉业务功能。
     * 这里返回 ready=true 只表示「本环节存在」，是否标 AI 由调用方按数据来源决定。
     */
    public State evaluate(AiTaskType task, List<AiModel> enabledModels, AiSwitchGuard.Snapshot snapshot) {
        if (!task.isLlmUsable()) {
            return new State(true, Code.RULE_ONLY, Code.RULE_ONLY.getMessage());
        }
        AiSwitchGuard.State gate = snapshot.gate(task);
        if (!gate.enabled()) {
            Code code = gate.reason() == AiSwitchGuard.Reason.TASK_DISABLED
                    ? Code.TASK_DISABLED : Code.AI_DISABLED;
            return State.of(code, gate.message());
        }
        // 口令缺失时所有模型都解不出密钥，此时报「无可用模型」会把管理员引去重复配模型
        if (!credentialCipher.isAvailable()) {
            return State.of(Code.CREDENTIAL, "未配置 AI_CREDENTIAL_KEY，模型密钥无法解密");
        }
        if (!modelResolver.hasCapableModel(enabledModels, task)) {
            return State.of(Code.NO_MODEL, noModelReason(task, enabledModels));
        }
        return State.ok();
    }

    /**
     * NO_MODEL 的成因按模型点名：只列本环节的要求，管理员就得拿着每个模型去比对能力位与分级，
     * 而页面上那一格是给处置动作用的，不是模型清单，所以最多列三个。
     */
    private String noModelReason(AiTaskType task, List<AiModel> enabledModels) {
        if (enabledModels.isEmpty()) {
            return "还没有启用的模型，请到系统管理-AI 模型中添加";
        }
        List<String> gaps = new ArrayList<>();
        for (AiModel model : enabledModels) {
            String gap = modelResolver.missingRequirement(model, task);
            if (gap != null) {
                gaps.add(model.getModelName() + " " + gap);
            }
            if (gaps.size() == SHOWN_MODELS) {
                break;
            }
        }
        String tail = enabledModels.size() > gaps.size() ? " 等 " + enabledModels.size() + " 个启用模型" : "";
        return "已启用的模型都不满足本环节要求：" + String.join("；", gaps) + tail;
    }
}
