package com.supplychain.common.ai;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * S3 个人信息与凭据的正则打码，脱敏、失败结论与入站过滤共用同一套规则，
 * 否则三处口径会各自漂移（一处漏了银行卡，日志里就留着卡号）。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
public final class AiMask {

    private AiMask() {
    }

    /**
     * @param text      打码后的文本
     * @param chars     被替换掉的原字符数，落 ai_task_log.masked_chars
     * @param hitTypes  命中的类型名，落 ai_task_log.blocked_fields
     */
    public record Result(String text, int chars, Set<String> hitTypes) {
    }

    public static String mask(String text) {
        return maskAll(text).text();
    }

    /** 文本里是否仍残留 S3 串：出网前复扫与入站过滤都以此为准 */
    public static boolean hits(String text) {
        return !maskAll(text).hitTypes().isEmpty();
    }

    public static Result maskAll(String text) {
        if (text == null || text.isEmpty()) {
            return new Result("", 0, Set.of());
        }
        Tally tally = new Tally();
        String value = text;
        value = replace(value, AiPatterns.MOBILE, m -> keepHeadTail(m.group(1), 3, 4, "****"), tally, "MOBILE");
        value = replace(value, AiPatterns.ID_CARD, m -> "******************", tally, "ID_CARD");
        value = replace(value, AiPatterns.EMAIL, m -> maskEmail(m.group()), tally, "EMAIL");
        value = replace(value, AiPatterns.BANK_CARD, m -> keepHeadTail(m.group(), 4, 4, "************"), tally, "BANK_CARD");
        value = replace(value, AiPatterns.LANDLINE, m -> "****", tally, "LANDLINE");
        value = replace(value, AiPatterns.OPENID, m -> "***", tally, "OPENID");
        value = replace(value, AiPatterns.CREDENTIAL, m -> "***", tally, "CREDENTIAL");
        value = replace(value, AiPatterns.SIGNED_URL, m -> m.group(1) + "/***", tally, "SIGNED_URL");
        return new Result(value, tally.chars, tally.types);
    }

    /**
     * 按发起端隐去商业敏感词：管理端原样保留，门店端与供应商端命中即换占位。
     * 只作用于模型生成的说明性文字，不删业务数值。
     */
    public static String hideBusinessWords(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        String value = text;
        for (String word : AiPatterns.BUSINESS_WORDS) {
            value = value.replace(word, "**");
        }
        return value;
    }

    private static String replace(String text, Pattern pattern,
                                  Function<Matcher, String> replacement,
                                  Tally tally, String type) {
        Matcher matcher = pattern.matcher(text);
        if (!matcher.find()) {
            return text;
        }
        StringBuilder buffer = new StringBuilder();
        do {
            // 手机号与身份证打码后与原串等长，按首尾长度差计数会得到恒为 0 的 masked_chars
            tally.chars += matcher.group().length();
            tally.types.add(type);
            matcher.appendReplacement(buffer, Matcher.quoteReplacement(replacement.apply(matcher)));
        } while (matcher.find());
        matcher.appendTail(buffer);
        return buffer.toString();
    }

    private static String keepHeadTail(String value, int head, int tail, String middle) {
        if (value.length() <= head + tail) {
            return middle;
        }
        return value.substring(0, head) + middle + value.substring(value.length() - tail);
    }

    private static String maskEmail(String email) {
        int at = email.indexOf('@');
        if (at <= 0) {
            return "***";
        }
        return email.charAt(0) + "***" + email.substring(at);
    }

    /** 一次 maskAll 的累积态：命中的类型与被打掉的字符数 */
    private static final class Tally {
        private final Set<String> types = new LinkedHashSet<>();
        private int chars;
    }
}
