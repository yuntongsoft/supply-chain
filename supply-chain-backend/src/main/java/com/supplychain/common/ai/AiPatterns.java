package com.supplychain.common.ai;

import java.util.Set;
import java.util.regex.Pattern;

/**
 * 脱敏与入站过滤共用的规则集。版本位 {@link #VERSION} 随日志落库，
 * 规则调整后能区分是哪一版脱敏产出的结果。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
public final class AiPatterns {

    /** 脱敏规则版本，改正则或词表时同步递增 */
    public static final String VERSION = "v1";

    /** 手机号（含 +86 与前导分隔） */
    public static final Pattern MOBILE = Pattern.compile("(?<![0-9])(?:\\+?86[- ]?)?(1[3-9]\\d{9})(?![0-9])");

    /** 二代身份证：18 位，含生日段与末位校验位，更短的旧证形态不在这里兜 */
    public static final Pattern ID_CARD = Pattern.compile("(?<![0-9A-Za-z])\\d{6}(?:19|20)\\d{2}(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\\d|3[01])\\d{3}[0-9Xx](?![0-9A-Za-z])");

    public static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");

    /** 银行卡号（16~19 位连续数字） */
    public static final Pattern BANK_CARD = Pattern.compile("(?<![0-9])\\d{16,19}(?![0-9])");

    public static final Pattern LANDLINE = Pattern.compile("(?<![0-9])0\\d{2,3}-?\\d{7,8}(?![0-9])");

    /** 带 token/key/sign 的 URL，整串替换只留协议与域名 */
    public static final Pattern SIGNED_URL = Pattern.compile(
            "(https?://[^/\\s]+)[^\\s]*[?&](?:token|key|sign|access_key|apikey|secret)=[^&\\s]*",
            Pattern.CASE_INSENSITIVE);

    /** 常见凭据串：sk- 开头的密钥、Bearer 段 */
    public static final Pattern CREDENTIAL = Pattern.compile(
            "(?i)\\b(?:sk|pk|api[_-]?key|bearer)[_-]?[0-9a-z]{8,}\\b");

    /** 微信 openid：固定 28 位且以小写 o 开头，短于这个长度的业务编码不会误伤 */
    public static final Pattern OPENID = Pattern.compile("(?<![0-9A-Za-z])o[0-9A-Za-z_-]{27}(?![0-9A-Za-z])");

    /**
     * 商业敏感中文词表（§6.4 第 7 步）。门店端与供应商端的入站兜底按发起端隐去，
     * 它是第二道兜底，不替代「两端出参类不定义 rationale 字段」。
     */
    public static final Set<String> BUSINESS_WORDS = Set.of(
            "进价", "采购价", "供货价", "成本", "毛利", "毛利率", "单价", "报价", "结算条款");

    private AiPatterns() {
    }
}
