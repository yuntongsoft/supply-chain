package com.supplychain.common.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 一次对话请求的归一描述，Jackson 序列化后即 OpenAI 兼容的 /chat/completions 载荷
 *
 * @param messages    消息列表，content 为 String 或多模态数组
 * @param jsonMode    是否下发 response_format=json_object
 * @param temperature 采样温度，为空用模型配置
 * @param maxTokens   单次回复上限
 * @param timeoutMs   本次请求超时
 * @author supply-chain
 * @since 2026-12-04
 */
public record AiChatRequest(List<AiChatMessage> messages,
                            boolean jsonMode,
                            Double temperature,
                            Integer maxTokens,
                            int timeoutMs) {

    /**
     * @param role    system / user / assistant
     * @param content String 或 List&lt;Map&lt;String,Object&gt;&gt;（多模态 text + image_url）
     */
    public record AiChatMessage(String role, Object content) {

        public static AiChatMessage text(String role, String content) {
            return new AiChatMessage(role, content);
        }

        /** 视觉通道的一条用户消息：OpenAI 兼容协议要求 content 落成 text + image_url 的数组 */
        public static AiChatMessage images(String role, String text, List<String> imageDataUrls) {
            List<Map<String, Object>> parts = new ArrayList<>(imageDataUrls.size() + 1);
            parts.add(Map.of("type", "text", "text", text));
            for (String dataUrl : imageDataUrls) {
                parts.add(Map.of("type", "image_url", "image_url", Map.of("url", dataUrl)));
            }
            return new AiChatMessage(role, parts);
        }
    }
}
