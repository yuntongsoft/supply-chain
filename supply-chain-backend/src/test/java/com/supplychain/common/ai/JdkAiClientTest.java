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

    /** 思考模型会把 max_tokens 全花在思维链上，此时结论要指向回复上限，否则管理员会去查网络 */
    @Test
    void emptyReplyCutByTokenBudgetMustPointAtTheCeiling() throws Exception {
        String detail = failDetail("{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"\"},"
                + "\"finish_reason\":\"length\"}]}");

        assertTrue(detail.contains("思维链"), detail);
    }

    @Test
    void emptyReplyWithAnotherFinishReasonMustCarryIt() throws Exception {
        String detail = failDetail("{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"\"},"
                + "\"finish_reason\":\"content_filter\"}]}");

        assertTrue(detail.contains("content_filter"), detail);
    }

    /** 结束原因本该是短枚举，超长的是上游脏值，不能整段拼进给管理员看的结论里 */
    @Test
    void oversizedFinishReasonMustNotBeEchoed() throws Exception {
        String detail = failDetail("{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"\"},"
                + "\"finish_reason\":\"" + "x".repeat(40) + "\"}]}");

        assertTrue(detail.contains("模型返回内容为空"), detail);
        assertFalse(detail.contains("xxxx"), detail);
    }

    private String failDetail(String body) throws IOException {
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
                    "", "stub", false, 1, 1024, 5000, 0.2);
            AiChatResponse response = new JdkAiClient(new ObjectMapper()).chat(endpoint,
                    new AiChatRequest(List.of(AiChatRequest.AiChatMessage.text("user", "ping")), false, 0.0, 128, 5000));

            assertEquals(AiErrorCode.BAD_JSON, response.errorCode());
            assertEquals(200, response.httpStatus());
            return response.errorBody();
        } finally {
            server.stop(0);
        }
    }
}
