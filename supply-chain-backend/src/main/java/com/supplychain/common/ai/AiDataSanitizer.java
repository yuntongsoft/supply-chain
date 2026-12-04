package com.supplychain.common.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 上送数据的唯一脱敏点，顺序与 ai-integration-plan §6.4 一致：
 * 白名单 → 主体匿名化 → 正则打码 → 分级拦截 → 出网前复扫 → 版本位。
 * 出网前那道正则管的是手机号与身份证，管不住「多发了一个库里本来就有的成本字段」，
 * 所以字段白名单是 S2 出境的唯一守点，不做「降一档照样送」。
 *
 * 白名单与分级拦截按键名生效、逐层递归：明细数组统一登记为 rows，
 * rows 里每个商品的单价与成本同样要被拦住，不会因为套了一层就出得去。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiDataSanitizer {

    /** 需要匿名化的主体键，映射只在单次调用内存活 */
    private static final Set<String> SUBJECT_KEYS = Set.of(
            "supplierName", "storeName", "operatorName", "contactName", "customerName", "realName", "userName");

    /** S3 键无条件剔除：姓名之外的个人标识不允许以任何形态进 prompt */
    private static final Set<String> PII_KEYS = Set.of(
            "phone", "mobile", "tel", "idcard", "idnumber", "email", "address", "openid", "bankcard", "password");

    /** 键名 → 匿名代号前缀 */
    private static final Map<String, String> SUBJECT_PREFIX = Map.of(
            "supplierName", "供应商#", "storeName", "门店#", "operatorName", "操作员#",
            "contactName", "联系人#", "customerName", "客户#", "realName", "联系人#", "userName", "账号#");

    private final ObjectMapper objectMapper;

    /**
     * @param task             环节登记信息，白名单与分级上限来自枚举
     * @param payload          调用侧组装的宽字段，未登记键在此被剔除
     * @param modelSensitivity 目标模型允许上送的最高分级
     */
    public AiSanitized sanitize(AiTaskType task, Map<String, Object> payload, int modelSensitivity) {
        Ctx ctx = new Ctx(task, modelSensitivity);
        Map<String, Object> kept = payload == null
                ? new LinkedHashMap<>() : filterMap(payload, ctx);

        Set<String> missing = new LinkedHashSet<>();
        for (String required : task.getRequiredFields()) {
            if (!kept.containsKey(required) || isEmpty(kept.get(required))) {
                missing.add(required);
            }
        }

        String prompt = toJson(kept);
        // 第 6 步：出网前复扫。打码只处理过值，键名与嵌套结构里的残留在这里兜住，命中即中止
        AiMask.Result rescan = AiMask.maskAll(prompt);
        if (!rescan.hitTypes().isEmpty()) {
            for (String type : rescan.hitTypes()) {
                ctx.blocked.add("SCAN:" + type);
            }
            log.warn("[AI脱敏] 出网前复扫命中，task={}, types={}", task.getCode(), rescan.hitTypes());
        }
        return new AiSanitized(prompt, ctx.masked, ctx.blocked, ctx.aliases,
                !rescan.hitTypes().isEmpty(), missing);
    }

    /**
     * 把匿名代号换回真实主体，只在结果回填给发起端之前调用
     */
    public String restore(String text, Map<String, String> aliases) {
        if (text == null || aliases == null || aliases.isEmpty()) {
            return text;
        }
        String value = text;
        for (Map.Entry<String, String> entry : aliases.entrySet()) {
            value = value.replace(entry.getKey(), entry.getValue());
        }
        return value;
    }

    /**
     * 入站过滤：模型回复里再出现 S3 串时整条丢弃（返回 null），不做打码后交付；
     * 未命中 S3 时按发起端隐去商业词——管理端原样保留。
     */
    public String inboundFilter(String text, AiEnd end) {
        if (text == null) {
            return null;
        }
        if (AiMask.hits(text)) {
            return null;
        }
        return end == AiEnd.ADMIN ? text : AiMask.hideBusinessWords(text);
    }

    private Map<String, Object> filterMap(Map<?, ?> source, Ctx ctx) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : source.entrySet()) {
            String key = String.valueOf(entry.getKey());
            if (PII_KEYS.contains(key.toLowerCase())) {
                ctx.blocked.add("PII:" + key);
                continue;
            }
            if (!ctx.task.getPayloadFields().contains(key)) {
                ctx.blocked.add("FIELD:" + key);
                continue;
            }
            if (ctx.task.getSensitiveFields().contains(key) && ctx.modelSensitivity < 2) {
                // 整列剔除，只保留调用侧另行提供的派生相对量（归一化得分、排名、区间）
                ctx.blocked.add("LEVEL:" + key);
                continue;
            }
            if (SUBJECT_KEYS.contains(key)) {
                out.put(key, alias(key, String.valueOf(entry.getValue()), ctx));
                continue;
            }
            out.put(key, walk(entry.getValue(), ctx));
        }
        return out;
    }

    private Object walk(Object value, Ctx ctx) {
        if (value instanceof Map<?, ?> map) {
            return filterMap(map, ctx);
        }
        if (value instanceof Collection<?> list) {
            List<Object> out = new ArrayList<>(list.size());
            for (Object item : list) {
                out.add(walk(item, ctx));
            }
            return out;
        }
        if (value instanceof String text) {
            AiMask.Result result = AiMask.maskAll(text);
            ctx.masked += result.chars();
            ctx.blocked.addAll(result.hitTypes());
            return result.text();
        }
        return value;
    }

    private String alias(String key, String realName, Ctx ctx) {
        if (realName == null || realName.isBlank() || "null".equals(realName)) {
            return realName;
        }
        // 同一个真实主体在一次调用内复用同一个代号，否则模型会把两家看成三家
        for (Map.Entry<String, String> entry : ctx.aliases.entrySet()) {
            if (entry.getValue().equals(realName)) {
                return entry.getKey();
            }
        }
        int index = ctx.counters.merge(key, 1, Integer::sum);
        String code = SUBJECT_PREFIX.getOrDefault(key, "主体#") + index;
        ctx.aliases.put(code, realName);
        return code;
    }

    private boolean isEmpty(Object value) {
        if (value == null) {
            return true;
        }
        if (value instanceof String text) {
            return text.isBlank();
        }
        if (value instanceof Collection<?> list) {
            return list.isEmpty();
        }
        return value instanceof Map<?, ?> map && map.isEmpty();
    }

    private String toJson(Map<String, Object> value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            log.warn("[AI脱敏] 载荷序列化失败，按无数据降级", e);
            return "{}";
        }
    }

    /** 单次调用的累积态：映射与计数都不跨请求存活 */
    private static final class Ctx {
        private final AiTaskType task;
        private final int modelSensitivity;
        private final Set<String> blocked = new LinkedHashSet<>();
        private final Map<String, String> aliases = new LinkedHashMap<>();
        private final Map<String, Integer> counters = new LinkedHashMap<>();
        private int masked;

        private Ctx(AiTaskType task, int modelSensitivity) {
            this.task = task;
            this.modelSensitivity = modelSensitivity;
        }
    }
}
