package com.supplychain.common.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 「HTTP 200 但正文为空」只有在真 HTTP 上才复现得出来，这里起本机回环端口，不外连。
 */
class JdkAiClientTest {

    private static final String CUT_BY_LENGTH = "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"\"},"
            + "\"finish_reason\":\"length\"}]}";

    /** 思考模型会把 max_tokens 全花在思维链上，这属于回复上限不够，不能报成「内容无法解析」让人去查网络 */
    @Test
    void emptyReplyCutByTokenBudgetMustPointAtTheCeiling() throws Exception {
        AiChatResponse response = fail(CUT_BY_LENGTH, 128);

        assertEquals(AiErrorCode.TOKEN_LIMIT, response.errorCode());
        assertTrue(response.errorBody().contains("思维链"), response.errorBody());
    }

    /** 同一个问题第一次能答第二次被吃满时，只有具体数字能证明是配置不够，所以结论要把生效的上限报出来 */
    @Test
    void emptyReplyCutByTokenBudgetMustNameTheCeiling() throws Exception {
        AiChatResponse response = fail(CUT_BY_LENGTH, 1024);

        assertTrue(response.errorBody().contains("1024"), response.errorBody());
    }

    /** 两处都没填上限时不限制，此时不能让人去找一个根本不存在的输入框 */
    @Test
    void emptyReplyWithoutAnyCeilingMustNotPointAtTheSetting() throws Exception {
        AiChatResponse response = fail(CUT_BY_LENGTH, null);

        assertTrue(response.errorBody().contains("没设回复上限"), response.errorBody());
        assertFalse(response.errorBody().contains("本次上限"), response.errorBody());
    }

    @Test
    void emptyReplyWithAnotherFinishReasonMustCarryIt() throws Exception {
        AiChatResponse response = fail("{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"\"},"
                + "\"finish_reason\":\"content_filter\"}]}", 128);

        assertEquals(AiErrorCode.BAD_JSON, response.errorCode());
        assertTrue(response.errorBody().contains("content_filter"), response.errorBody());
    }

    /** 结束原因本该是短枚举，超长的是上游脏值，不能整段拼进给管理员看的结论里 */
    @Test
    void oversizedFinishReasonMustNotBeEchoed() throws Exception {
        AiChatResponse response = fail("{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"\"},"
                + "\"finish_reason\":\"" + "x".repeat(40) + "\"}]}", 128);

        assertTrue(response.errorBody().contains("模型返回内容为空"), response.errorBody());
        assertFalse(response.errorBody().contains("xxxx"), response.errorBody());
    }

    /** 上限只有一处来源：调用侧没带就退到模型行配置，测试里把两者一起定死，免得断言到的是另一档 */
    private AiChatResponse fail(String body, Integer maxTokens) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            byte[] payload = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, payload.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(payload);
            }
        });
        server.start();
        try {
            AiEndpoint endpoint = new AiEndpoint(1L, "本机桩", 0,
                    "http://127.0.0.1:" + server.getAddress().getPort() + "/v1/chat/completions",
                    "", "stub", false, 1, maxTokens, 5000, 0.2);
            AiChatResponse response = new JdkAiClient(new ObjectMapper()).chat(endpoint,
                    new AiChatRequest(List.of(AiChatRequest.AiChatMessage.text("user", "ping")), false, 0.0,
                            maxTokens, 5000));

            assertEquals(200, response.httpStatus());
            return response;
        } finally {
            server.stop(0);
        }
    }
}
