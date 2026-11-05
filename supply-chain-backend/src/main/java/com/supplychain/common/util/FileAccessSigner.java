package com.supplychain.common.util;

import cn.hutool.core.util.StrUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * 文件访问签名器
 * 为预览、下载地址生成带过期时间的 HMAC 签名，避免未登录用户通过枚举 ID 读取文件
 *
 * @author supply-chain
 * @since 2026-11-02
 */
@Component
public class FileAccessSigner {

    private static final String HMAC_SHA256 = "HmacSHA256";

    /** 签名有效期（秒） */
    private static final long TTL_SECONDS = 1800L;

    /** HMAC-SHA256 密钥最小长度（字节） */
    private static final int MIN_SECRET_BYTES = 32;

    private final byte[] secret;

    public FileAccessSigner(@Value("${file.access-secret:}") String secret) {
        if (StrUtil.isBlank(secret)) {
            throw new IllegalArgumentException(
                    "未配置文件访问签名密钥 file.access-secret，请通过环境变量 FILE_ACCESS_SECRET 设置");
        }
        byte[] key = secret.getBytes(StandardCharsets.UTF_8);
        if (key.length < MIN_SECRET_BYTES) {
            throw new IllegalArgumentException(
                    "文件访问签名密钥长度不足 32 字节，请更换更长的 FILE_ACCESS_SECRET");
        }
        this.secret = key;
    }

    /**
     * 为文件 ID 与过期时间生成签名
     */
    public String sign(Long fileId, long expiresAt) {
        try {
            Mac mac = Mac.getInstance(HMAC_SHA256);
            mac.init(new SecretKeySpec(secret, HMAC_SHA256));
            byte[] digest = mac.doFinal((fileId + ":" + expiresAt).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException("文件访问签名失败", e);
        }
    }

    /**
     * 拼接带签名的文件访问地址
     *
     * @param baseUrl 服务地址
     * @param path    接口路径前缀，以斜杠结尾
     * @param fileId  文件 ID
     */
    public String buildSignedUrl(String baseUrl, String path, Long fileId) {
        long expiresAt = System.currentTimeMillis() / 1000 + TTL_SECONDS;
        return baseUrl + path + fileId + "?expires=" + expiresAt + "&sign=" + sign(fileId, expiresAt);
    }

    /**
     * 校验文件访问签名，签名缺失、过期或不匹配均返回 false
     */
    public boolean verify(Long fileId, Long expiresAt, String sign) {
        if (fileId == null || expiresAt == null || StrUtil.isBlank(sign)) {
            return false;
        }
        if (expiresAt < System.currentTimeMillis() / 1000) {
            return false;
        }
        byte[] expected = sign(fileId, expiresAt).getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, sign.getBytes(StandardCharsets.UTF_8));
    }
}
