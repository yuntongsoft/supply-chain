package com.supplychain.common.ai;

import java.util.List;

/**
 * 解析后的模型连接信息：基址 + 端点 + 密钥明文，只在单次调用内存活，不进缓存、不出 common/ai
 *
 * @author supply-chain
 * @since 2026-12-04
 */
public record AiEndpoint(Long modelId,
                         String displayName,
                         Integer endpointType,
                         String chatUrl,
                         String apiKey,
                         String model,
                         List<String> capabilities,
                         boolean supportsJsonMode,
                         int sensitivityLevel,
                         Integer maxTokens,
                         Integer timeoutMs,
                         Double temperature) {

    /** 连通测试要主动带 response_format 去探对方是否支持，不能被自身已有的标记挡住 */
    public AiEndpoint forcingJsonMode() {
        return supportsJsonMode ? this : new AiEndpoint(modelId, displayName, endpointType, chatUrl, apiKey,
                model, capabilities, true, sensitivityLevel, maxTokens, timeoutMs, temperature);
    }
}
