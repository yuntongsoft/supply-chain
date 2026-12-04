package com.supplychain.common.ai;

import com.supplychain.common.exception.BusinessException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 密钥只写不回显的前提是密文可用且解不开时不炸链：口令缺失或变更后必须让调用侧
 * 拿到「不可用」而不是异常，否则一条坏记录会把整次选模带崩。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
class AiCredentialCipherTest {

    private static final String KEY = "unit-test-credential-key-0123456789abcdef";
    private static final String PLAIN = "sk-live-abcdef123456";

    @Test
    void encryptThenDecryptMustRoundTrip() {
        AiCredentialCipher cipher = new AiCredentialCipher(KEY);

        assertTrue(cipher.isAvailable());
        String encrypted = cipher.encrypt(PLAIN);
        assertTrue(encrypted.startsWith("v1:"));
        assertNotEquals(PLAIN, encrypted);
        assertEquals(PLAIN, cipher.decrypt(encrypted));
    }

    /** 同一口令两次密文不同：IV 随机，泄漏一条密文不能推出另一条 */
    @Test
    void samePlainTextMustNotProduceSameCipherText() {
        AiCredentialCipher cipher = new AiCredentialCipher(KEY);

        assertNotEquals(cipher.encrypt(PLAIN), cipher.encrypt(PLAIN));
    }

    @Test
    void shortKeyMustDisableCipherInsteadOfStartingWithWeakKey() {
        AiCredentialCipher cipher = new AiCredentialCipher("too-short");

        assertFalse(cipher.isAvailable());
        assertEquals("", cipher.decrypt("v1:AAAA"));
        assertThrows(BusinessException.class, () -> cipher.encrypt(PLAIN));
    }

    @Test
    void blankKeyMustDisableCipher() {
        assertFalse(new AiCredentialCipher(" ").isAvailable());
        assertFalse(new AiCredentialCipher(null).isAvailable());
    }

    /** 换过环境变量后旧密文解不开，必须按「无密钥」处理而不是抛异常 */
    @Test
    void tamperedOrForeignCipherTextMustDecryptToEmpty() {
        AiCredentialCipher cipher = new AiCredentialCipher(KEY);

        assertEquals("", cipher.decrypt("v1:not-base64!!"));
        assertEquals("", cipher.decrypt("v1:AAAAAAAAAAAAAAAAAAAAAA=="));
        assertEquals("", new AiCredentialCipher("another-credential-key-0123456789abcdef")
                .decrypt(cipher.encrypt(PLAIN)));
        assertEquals("", cipher.decrypt(null));
        assertEquals("", cipher.decrypt(""));
    }
}
