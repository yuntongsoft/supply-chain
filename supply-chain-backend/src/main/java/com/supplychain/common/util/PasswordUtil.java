package com.supplychain.common.util;

import cn.hutool.core.util.RandomUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.BCrypt;
import cn.hutool.crypto.digest.DigestUtil;

import java.util.regex.Pattern;

/**
 * 密码工具类
 *
 * <p>新密码统一使用 BCrypt 加盐哈希存储；同时兼容历史数据：
 * 32 位十六进制视为旧版无盐 MD5，登录校验成功后由调用方升级为 BCrypt。</p>
 *
 * @author supply-chain
 * @since 2026-05-12
 */
public final class PasswordUtil {

    /** 新密码长度区间，前后端与小程序必须保持一致 */
    public static final int MIN_LENGTH = 8;
    public static final int MAX_LENGTH = 32;

    public static final String POLICY_MESSAGE = "密码需为8-32位，且同时包含字母和数字";

    private static final String POLICY_REGEX = "^(?=.*[A-Za-z])(?=.*\\d).{8,32}$";

    private static final Pattern LEGACY_MD5_PATTERN = Pattern.compile("^[a-fA-F0-9]{32}$");

    private static final Pattern POLICY_PATTERN = Pattern.compile(POLICY_REGEX);

    private static final String PASSWORD_CHARS =
            "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";

    private PasswordUtil() {
    }

    /**
     * 新密码是否符合长度与字符组合要求
     */
    public static boolean isPolicyCompliant(String rawPassword) {
        return rawPassword != null && POLICY_PATTERN.matcher(rawPassword).matches();
    }

    /**
     * 生成符合密码策略的随机明文密码，用于管理员重置账号密码
     */
    public static String randomPassword() {
        for (int i = 0; i < 10; i++) {
            String candidate = RandomUtil.randomString(PASSWORD_CHARS, 12);
            if (isPolicyCompliant(candidate)) {
                return candidate;
            }
        }
        return "Aa1b2C3d4E5f";
    }

    /**
     * 对明文密码做 BCrypt 加盐哈希，每次结果均不相同
     *
     * @param rawPassword 明文密码
     * @return BCrypt 哈希串
     */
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

    /**
     * 判断是否为旧版无盐 MD5 哈希，依据是 32 位十六进制格式
     *
     * @param storedPassword 库中存储的密码串或前端上送的密码
     * @return 符合 32 位十六进制格式时为 true
     */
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
