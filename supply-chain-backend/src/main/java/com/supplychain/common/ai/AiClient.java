package com.supplychain.common.ai;

/**
 * 出网唯一出口的抽象：实现只有 {@link JdkAiClient}，测试注入 stub。
 * 业务代码不允许实现或持有本接口的 HTTP 细节。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
public interface AiClient {

    /**
     * 发起一次对话补全，任何异常都归一成失败结果，不外抛
     *
     * @param endpoint 已解密的模型连接信息
     * @param request  归一请求
     */
    AiChatResponse chat(AiEndpoint endpoint, AiChatRequest request);
}
