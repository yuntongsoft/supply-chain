package com.supplychain.common.util;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONUtil;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * ID 列表解析工具，兼容 JSON 数组与逗号分隔的历史格式
 *
 * @author supply-chain
 * @since 2026-11-05
 */
@Slf4j
public final class IdListParser {

    private IdListParser() {
    }

    /**
     * 解析 ID 列表，空值返回空列表，非法元素跳过并记录告警
     */
    public static List<Long> parse(String value) {
        if (value == null || value.isBlank()) {
            return Collections.emptyList();
        }
        String trimmed = value.trim();
        try {
            JSONArray array = JSONUtil.parseArray(trimmed);
            List<Long> ids = new ArrayList<>(array.size());
            for (Object element : array) {
                Long id = toLong(element);
                if (id != null) {
                    ids.add(id);
                }
            }
            return ids;
        } catch (Exception e) {
            log.warn("[ID列表解析] 非 JSON 数组格式，按逗号分隔处理: {}", trimmed);
        }

        List<Long> ids = new ArrayList<>();
        for (String token : trimmed.replaceAll("[\\[\\]\\s]", "").split(",")) {
            if (token.isEmpty()) {
                continue;
            }
            try {
                ids.add(Long.parseLong(token));
            } catch (NumberFormatException e) {
                log.warn("[ID列表解析] 忽略非法ID: {}", token);
            }
        }
        return ids;
    }

    private static Long toLong(Object element) {
        if (element == null) {
            return null;
        }
        if (element instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(element).trim());
        } catch (NumberFormatException e) {
            log.warn("[ID列表解析] 忽略非法ID: {}", element);
            return null;
        }
    }
}
