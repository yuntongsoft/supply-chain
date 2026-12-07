package com.supplychain.common.ai;

import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 提示词目录：resources/ai/prompt/{task_type}.txt，版本号随 ai_task_log.prompt_version 落库，
 * 出问题能定位是哪一版提示词。文件缺失时退回通用骨架，不因缺文件而模型调用失败。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Slf4j
@Component
public class AiPromptCatalog {

    /** 提示词整体版本，改动任一提示词时递增；v4 重写了协同分析段四份：异常草稿加归类段与「缺清单即留空」，审批风险改为照抄上送数字，报表问答换成目录取数描述，周报补「不得声称已导出/已补货」 */
    public static final String VERSION = "v4";

    private static final String LOCATION = "ai/prompt/";
    private static final String FALLBACK_FILE = "_default";

    private final Map<String, String> cache = new ConcurrentHashMap<>();

    public String systemPrompt(AiTaskType task) {
        return cache.computeIfAbsent(task.getCode(), code -> read(code));
    }

    private String read(String code) {
        String content = load(LOCATION + code + ".txt");
        if (content == null) {
            content = load(LOCATION + FALLBACK_FILE + ".txt");
        }
        return content == null ? "" : content;
    }

    private String load(String path) {
        ClassPathResource resource = new ClassPathResource(path);
        if (!resource.exists()) {
            return null;
        }
        try (InputStream in = resource.getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).strip();
        } catch (Exception e) {
            log.warn("[AI提示词] 读取失败: {}", path, e);
            return null;
        }
    }
}
