package com.supplychain.common.ai;

import com.supplychain.common.exception.BusinessException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 地址归一：管理员粘的是控制台整串，落库只存基址，拼错时上游只回 404，
 * 现场分不清是自己拼错还是对方没这个型号，所以必须在保存时就拦。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
class AiUrlSupportTest {

    @Test
    void stripEndpointSuffixAndTrailingSlash() {
        assertEquals("https://api.vendor.com/v1",
                AiUrlSupport.normalizeBaseUrl("https://api.vendor.com/v1/chat/completions", 1));
        assertEquals("https://api.vendor.com/v1",
                AiUrlSupport.normalizeBaseUrl(" https://api.vendor.com/v1/chat/completions/ ", 1));
        assertEquals("https://api.vendor.com/v1",
                AiUrlSupport.normalizeBaseUrl("https://api.vendor.com/v1/chat/completions/", 1));
        assertEquals("https://api.vendor.com/v1",
                AiUrlSupport.normalizeBaseUrl("https://api.vendor.com/v1/models", 1));
    }

    /** 本机 Ollama/vLLM 靠本地这一档才接得进来，云端必须 https */
    @Test
    void httpIsAllowedOnlyForLocalEndpoint() {
        assertEquals("http://localhost:11434",
                AiUrlSupport.normalizeBaseUrl("http://localhost:11434", AiUrlSupport.ENDPOINT_LOCAL));
        assertEquals("http://192.168.1.20:8000/v1",
                AiUrlSupport.normalizeBaseUrl("http://192.168.1.20:8000/v1", null));
        assertThrows(BusinessException.class,
                () -> AiUrlSupport.normalizeBaseUrl("http://api.vendor.com/v1", 1));
    }

    @Test
    void rejectNonHttpAndHostlessAddresses() {
        assertThrows(BusinessException.class, () -> AiUrlSupport.normalizeBaseUrl("ftp://a.com/v1", 0));
        assertThrows(BusinessException.class, () -> AiUrlSupport.normalizeBaseUrl("localhost:11434", 0));
        assertThrows(BusinessException.class, () -> AiUrlSupport.normalizeBaseUrl("  ", 0));
    }

    @Test
    void chatUrlMustNotDoubleTheVersionSegment() {
        assertEquals("https://api.vendor.com/v1/chat/completions",
                AiUrlSupport.resolveChatUrl("https://api.vendor.com/v1"));
        assertEquals("https://api.vendor.com/v1/chat/completions",
                AiUrlSupport.resolveChatUrl("https://api.vendor.com/"));
        assertEquals("http://localhost:11434/v1/chat/completions",
                AiUrlSupport.resolveChatUrl("http://localhost:11434"));
        assertEquals("https://api.vendor.com/openai/v1/chat/completions",
                AiUrlSupport.resolveChatUrl("https://api.vendor.com/openai/v1"));
        assertThrows(BusinessException.class,
                () -> AiUrlSupport.resolveChatUrl("https://api.vendor.com/v1/v1"));
    }

    @Test
    void blankBaseUrlMustFailInsteadOfCallingRoot() {
        assertThrows(BusinessException.class, () -> AiUrlSupport.resolveChatUrl(null));
        assertThrows(BusinessException.class, () -> AiUrlSupport.resolveChatUrl("   "));
    }
}
