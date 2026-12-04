package com.supplychain.common.ai;

import com.supplychain.common.exception.BusinessException;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 模型地址规范化。管理员粘贴的是控制台整串，常见形态有四种，
 * 拼错时上游回 404，现场看不出是自己拼错还是对方没这个型号，所以保存时就归一。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
public final class AiUrlSupport {

    /** 基址末尾可能误粘的端点后缀 */
    private static final String[] ENDPOINT_SUFFIXES = {"/chat/completions", "/completions", "/embeddings", "/models"};

    private static final Pattern VERSION_SEGMENT = Pattern.compile("/v\\d+$");

    /** 0-本地/内网、1-国内云、2-海外云 */
    public static final int ENDPOINT_LOCAL = 0;

    private AiUrlSupport() {
    }

    /**
     * 校验并归一基址：协议按 endpoint_type 判，云端只允许 https，本地/内网允许 http
     * （本机 Ollama/vLLM 靠这一档才接得进来），落库只存基址。
     *
     * @return 去掉端点后缀与尾斜杠的基址
     */
    public static String normalizeBaseUrl(String baseUrl, Integer endpointType) {
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new BusinessException("AI_URL_INVALID", "模型地址不能为空");
        }
        String value = baseUrl.trim();
        URI uri;
        try {
            uri = URI.create(value);
        } catch (Exception e) {
            throw new BusinessException("AI_URL_INVALID", "模型地址格式不正确");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            throw new BusinessException("AI_URL_INVALID", "模型地址必须以 http:// 或 https:// 开头");
        }
        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw new BusinessException("AI_URL_INVALID", "模型地址缺少主机名");
        }
        boolean local = endpointType == null || endpointType == ENDPOINT_LOCAL;
        if (!local && !"https".equals(scheme)) {
            throw new BusinessException("AI_URL_INVALID", "云端模型地址必须使用 https");
        }
        String path = uri.getRawPath() == null ? "" : uri.getRawPath();
        // 尾斜杠要先去掉：粘成 ".../v1/chat/completions/" 时按后缀匹配会失手，
        // 留着端点后缀入库，拼出的对话地址就成了 .../chat/completions/v1/chat/completions
        while (path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        String lower = path.toLowerCase(Locale.ROOT);
        for (String suffix : ENDPOINT_SUFFIXES) {
            if (lower.endsWith(suffix)) {
                path = path.substring(0, path.length() - suffix.length());
                lower = path.toLowerCase(Locale.ROOT);
            }
        }
        return scheme + "://" + uri.getAuthority() + path;
    }

    /**
     * 由基址拼出对话补全端点：基址已带版本段时只补 /chat/completions，
     * 否则补 /v1/chat/completions；结果禁止出现 /v1/v1 或以斜杠收尾。
     */
    public static String resolveChatUrl(String baseUrl) {
        String base = baseUrl == null ? "" : baseUrl.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        if (base.isEmpty()) {
            throw new BusinessException("AI_URL_INVALID", "模型地址不能为空");
        }
        String url = VERSION_SEGMENT.matcher(base).find()
                ? base + "/chat/completions"
                : base + "/v1/chat/completions";
        if (url.contains("/v1/v1") || url.endsWith("/")) {
            throw new BusinessException("AI_URL_INVALID", "模型地址版本段重复，请只填到基址");
        }
        return url;
    }
}
