package com.supplychain.common.ai;

import com.supplychain.common.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * 模型密钥的 AES-GCM 加解密。口令来自环境变量 AI_CREDENTIAL_KEY，
 * 与文件签名密钥分开：同一把口令既签 URL 又加模型密钥时，泄露一次会同时丢掉两类防线。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Slf4j
@Component
public class AiCredentialCipher {

    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int MIN_KEY_BYTES = 32;
    /** 密文带此前缀；无前缀的历史值仍按原样试解，别让一次格式调整把已存密钥全判成坏行 */
    private static final String PREFIX = "v1:";

    private final SecureRandom secureRandom = new SecureRandom();

    /**
     * 口令为空时不在启动期抛异常：AI 是可选能力，未配置口令的系统必须照常启动，
     * 拒绝动作推迟到保存/解密模型时，届时给明确提示（AI-0-4 验收）。
     */
    private final byte[] keyBytes;

    public AiCredentialCipher(@Value("${ai.credential-key:}") String credentialKey) {
        if (credentialKey == null || credentialKey.isBlank()) {
            this.keyBytes = null;
            return;
        }
        byte[] raw = credentialKey.getBytes(StandardCharsets.UTF_8);
        if (raw.length < MIN_KEY_BYTES) {
            log.warn("[AI] AI_CREDENTIAL_KEY 长度不足 32 字节，模型密钥功能不可用");
            this.keyBytes = null;
            return;
        }
        // 口令长度任意，SHA-256 归一成 256 位密钥，避免手工补齐
        this.keyBytes = sha256(raw);
    }

    public boolean isAvailable() {
        return keyBytes != null;
    }

    /** 落库格式：{@code v1:Base64(IV + 密文 + 认证标签)} */
    public String encrypt(String plainText) {
        requireAvailable();
        try {
            byte[] iv = new byte[IV_BYTES];
            secureRandom.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(keyBytes, "AES"), new GCMParameterSpec(TAG_BITS, iv));
            byte[] cipherText = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));
            byte[] packed = new byte[iv.length + cipherText.length];
            System.arraycopy(iv, 0, packed, 0, iv.length);
            System.arraycopy(cipherText, 0, packed, iv.length, cipherText.length);
            return PREFIX + Base64.getEncoder().encodeToString(packed);
        } catch (Exception e) {
            throw new BusinessException("AI_CIPHER_ERROR", "模型密钥加密失败");
        }
    }

    /**
     * 解密密钥，失败返回空串而不抛异常：选模型时单条记录坏了不能带崩整次调用
     */
    public String decrypt(String cipherText) {
        if (cipherText == null || cipherText.isBlank()) {
            return "";
        }
        if (keyBytes == null) {
            return "";
        }
        try {
            String payload = cipherText.startsWith(PREFIX) ? cipherText.substring(PREFIX.length()) : cipherText;
            byte[] packed = Base64.getDecoder().decode(payload);
            if (packed.length <= IV_BYTES) {
                return "";
            }
            byte[] iv = new byte[IV_BYTES];
            System.arraycopy(packed, 0, iv, 0, IV_BYTES);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(keyBytes, "AES"), new GCMParameterSpec(TAG_BITS, iv));
            byte[] plain = cipher.doFinal(packed, IV_BYTES, packed.length - IV_BYTES);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.warn("[AI] 模型密钥解密失败，请检查 AI_CREDENTIAL_KEY 是否变更");
            return "";
        }
    }

    private void requireAvailable() {
        if (keyBytes == null) {
            throw new BusinessException("AI_CREDENTIAL_MISSING",
                    "未配置模型密钥口令，请设置环境变量 AI_CREDENTIAL_KEY（至少 32 字节）后再保存");
        }
    }

    private static byte[] sha256(byte[] input) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(input);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
