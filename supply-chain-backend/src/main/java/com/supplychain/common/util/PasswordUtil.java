package com.supplychain.common.util;

import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.BCrypt;
import cn.hutool.crypto.digest.DigestUtil;

import java.util.regex.Pattern;

/**
 * 密码工具类
 *
 * <p>新密码统一使用 BCrypt 加盐哈希存储；同时兼容历史数据：
 * 32 位十六进制视为旧版无盐 MD5，登录校验成功后由调用方升级为 BCrypt。</p>
 */
public final class PasswordUtil {

    private static final Pattern LEGACY_MD5_PATTERN = Pattern.compile("^[a-fA-F0-9]{32}$");

    private PasswordUtil() {
    }

    public static String encode(String rawPassword) {
        return BCrypt.hashpw(rawPassword, BCrypt.gensalt());
    }

    /**
     * 校验密码，兼容 BCrypt 与旧版 MD5 存量数据
     */
    public static boolean matches(String rawPassword, String storedPassword) {
        if (StrUtil.isBlank(rawPassword) || StrUtil.isBlank(storedPassword)) {
            return false;
        }
        if (isLegacyMd5(storedPassword)) {
            // 旧版前端上送的是 MD5，禁止拿库中哈希值直接放行（pass-the-hash）
            return !isLegacyMd5(rawPassword) && DigestUtil.md5Hex(rawPassword).equalsIgnoreCase(storedPassword);
        }
        try {
            return BCrypt.checkpw(rawPassword, storedPassword);
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean isLegacyMd5(String storedPassword) {
        return storedPassword != null && LEGACY_MD5_PATTERN.matcher(storedPassword).matches();
    }

    /**
     * 登录成功后是否需要把旧版 MD5 升级为 BCrypt（仅当本次输入为明文时）
     */
    public static boolean shouldUpgrade(String rawPassword, String storedPassword) {
        return isLegacyMd5(storedPassword) && !isLegacyMd5(rawPassword);
    }
}
