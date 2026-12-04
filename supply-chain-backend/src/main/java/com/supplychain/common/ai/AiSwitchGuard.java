package com.supplychain.common.ai;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.module.system.entity.SysConfig;
import com.supplychain.module.system.mapper.SysConfigMapper;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 唯一开闸的读取点：只有 sys_config 的 ai_global_enabled，yml 里没有第二个「打开 AI」的入口。
 * 不复用 SysConfigService.getByCode——它在行缺失时抛 BusinessException，
 * 而这里的三态（行缺失 / 参数被禁用 / 值非 '1'）都必须平静地判「未启用」。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiSwitchGuard {

    /** 总闸键，值为 '1' 才开 */
    public static final String KEY_GLOBAL = "ai_global_enabled";

    /** 环节级收紧键，逗号分隔 task_type，只能收紧不能反向放开 */
    public static final String KEY_LLM_DISABLED = "ai_llm_disabled_tasks";

    /** 总闸开：写入侧与判定侧共用这两个常量，否则会出现「页面存得下、判定读不懂」的死配置 */
    public static final String VALUE_ON = "1";

    /** 总闸关 */
    public static final String VALUE_OFF = "0";

    private static final String ENABLED = "0";

    private final SysConfigMapper sysConfigMapper;

    /**
     * @param enabled 是否允许外呼
     * @param reason  关闭原因，排障时要能分清「删过参数行」和「关过参数值」
     */
    public record State(boolean enabled, Reason reason) {

        public String message() {
            return reason.message;
        }
    }

    @Getter
    public enum Reason {
        ON("AI 已开启"),
        ROW_MISSING("未找到 ai_global_enabled 参数行，需先执行 AI 基座迁移脚本"),
        ROW_DISABLED("ai_global_enabled 参数行已被禁用"),
        VALUE_OFF("AI 总开关处于关闭状态"),
        TABLE_MISSING("系统参数表不可用，AI 判定按未启用处理"),
        RULE_ONLY_TASK("本环节为纯规则环节，不调用大模型"),
        TASK_DISABLED("本环节已在环节级开关中关闭");

        private final String message;

        Reason(String message) {
            this.message = message;
        }
    }

    public State global() {
        return snapshot().global();
    }

    public boolean isEnabled() {
        return global().enabled();
    }

    /**
     * 本环节是否允许调用大模型：总闸开 + 环节本身接模型 + 未被环节级收紧
     */
    public State gate(AiTaskType task) {
        return snapshot().gate(task);
    }

    public boolean llmEnabled(AiTaskType task) {
        return gate(task).enabled();
    }

    public Set<String> disabledTasks() {
        return snapshot().disabledTasks();
    }

    /**
     * 一次参数读取的快照。entrances 与配置页要逐环节判定，每次判定重读一遍 sys_config
     * 就是把「一次判定一条 SELECT」的成本上限乘上环节数。
     */
    public Snapshot snapshot() {
        return new Snapshot(readRows());
    }

    public record Snapshot(Map<String, SysConfig> rows) {

        public State global() {
            return globalOf(rows);
        }

        public State gate(AiTaskType task) {
            State state = globalOf(rows);
            if (!state.enabled()) {
                return state;
            }
            if (!task.isLlmUsable()) {
                return new State(false, Reason.RULE_ONLY_TASK);
            }
            if (disabledOf(rows).contains(task.getCode())) {
                return new State(false, Reason.TASK_DISABLED);
            }
            return state;
        }

        public Set<String> disabledTasks() {
            return disabledOf(rows);
        }
    }

    /**
     * 纯规则环节出现在收紧串里属于配置错误，保存时要拒（AI-0-11）
     */
    public Set<String> unknownOrRuleOnlyTasks(String csv) {
        Set<String> bad = new LinkedHashSet<>();
        for (String code : parse(csv)) {
            AiTaskType task = AiTaskType.of(code);
            if (task == null || !task.isLlmUsable()) {
                bad.add(code);
            }
        }
        return bad;
    }

    /**
     * 两个键一次 SELECT 取回：判定链在业务请求上，参数读取次数就是它的成本上限
     *
     * @return null 表示参数表整体读不到（老库未跑迁移），调用侧按未启用处理
     */
    private Map<String, SysConfig> readRows() {
        try {
            List<SysConfig> list = sysConfigMapper.selectList(new LambdaQueryWrapper<SysConfig>()
                    .in(SysConfig::getConfigKey, List.of(KEY_GLOBAL, KEY_LLM_DISABLED)));
            Map<String, SysConfig> rows = new LinkedHashMap<>();
            for (SysConfig row : list) {
                rows.putIfAbsent(row.getConfigKey(), row);
            }
            return rows;
        } catch (Exception e) {
            log.warn("[AI开关] 读取 sys_config 失败，按未启用处理: {}", e.getMessage());
            return null;
        }
    }

    private static State globalOf(Map<String, SysConfig> rows) {
        if (rows == null) {
            return new State(false, Reason.TABLE_MISSING);
        }
        SysConfig row = rows.get(KEY_GLOBAL);
        if (row == null) {
            return new State(false, Reason.ROW_MISSING);
        }
        if (row.getStatus() != null && !ENABLED.equals(row.getStatus())) {
            return new State(false, Reason.ROW_DISABLED);
        }
        if (!VALUE_ON.equals(row.getConfigValue())) {
            return new State(false, Reason.VALUE_OFF);
        }
        return new State(true, Reason.ON);
    }

    private static Set<String> disabledOf(Map<String, SysConfig> rows) {
        return rows == null ? Set.of() : parse(rows.get(KEY_LLM_DISABLED));
    }

    private static Set<String> parse(SysConfig row) {
        if (row == null || (row.getStatus() != null && !ENABLED.equals(row.getStatus()))
                || row.getConfigValue() == null) {
            return Set.of();
        }
        return parse(row.getConfigValue());
    }

    private static Set<String> parse(String csv) {
        if (csv == null || csv.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }
}
