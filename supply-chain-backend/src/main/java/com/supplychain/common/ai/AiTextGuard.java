package com.supplychain.common.ai;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 模型自由文本交付前的三条判据，所有环节共用一处：超位宽、把话说成「单据或资金已经变了」、
 * 出现上送事实里指认不到的数字。命中任一条就不交付原文，结构化值照常给。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
public final class AiTextGuard {

    /** 命中判据时替换说明位的固定句子，不给空位也不留原文 */
    public static final String BLOCKED_TEXT = "本次依据未通过复核";

    /**
     * 改变单据或资金状态的动词：说出口就等于告诉审核人「这步已经做完了」。
     * 刻意不含报价、盘点、签收、分配——那些是对既有状态的正常描述，收进来会把整片说明位拦成空
     */
    private static final List<String> DONE_ACTIONS = List.of(
            "提交", "下单", "定单", "改价", "调价", "定价", "定标", "中标", "扣款", "扣减", "付款", "支付",
            "作废", "冲销", "驳回", "退款", "结清", "审核通过", "通过审核", "批准");

    /** 这类动词必须紧跟单据名或角色名才算「做完了」，单独出现（如「已确认收货」）是正常状态描述 */
    private static final List<String> ACTION_VERBS = List.of("生成", "创建", "发起", "通知", "确认");

    private static final List<String> DOC_OR_ROLE = List.of(
            "要货单", "采购单", "询价单", "入库单", "出库单", "盘点单", "调拨单", "退货单", "销售单",
            "工单", "订单", "单据", "供应商", "门店", "采购员", "审核人", "管理员");

    /** 「已/已经」与副词同句：无论后面跟什么动作都是替人做了事 */
    private static final Pattern CLAIM_ADVERB = Pattern.compile(
            "(?:已经|已)[^。！？；\\n]{0,24}?(?:自动|代为|代替|帮您|帮你|替你|系统)");

    private static final Pattern CLAIM_ACTION = Pattern.compile(
            "(?:已经|已)[^。！？；\\n]{0,12}?(?:" + String.join("|", DONE_ACTIONS) + ")");

    private static final Pattern CLAIM_DOC = Pattern.compile(
            "(?:已经|已)[^。！？；\\n]{0,6}?(?:" + String.join("|", ACTION_VERBS) + ")[^。！？；\\n]{0,12}?"
                    + "(?:" + String.join("|", DOC_OR_ROLE) + ")");

    /** 中文里数字与单位之间可能夹空格，小数、千分位与百分号都要能取到 */
    private static final Pattern NUMBER = Pattern.compile("\\d+(?:[.,]\\d+)*");

    /** 时间窗与序数不是金额，允许出现在说明里；单位必须紧跟数字，避免「200 天」这类漏判 */
    private static final List<String> WINDOW_UNITS = List.of("天内", "日内", "天", "日", "周", "个月", "小时", "分钟");

    private AiTextGuard() {
    }

    /**
     * @param facts 本次上送模型的结构化事实（数字与字符串混装），用于逐数字回查
     * @param extraPhrases 该环节自己追加的完成态短语，领域专属词不进通用层
     * @return 通过时为原文，否则为 {@link Verdict#blockedReason()} 说明的违规项
     */
    public static Verdict deliver(String text, int maxWidth, Collection<?> facts, Collection<String> extraPhrases) {
        if (text == null || text.isBlank()) {
            return Verdict.passed(null);
        }
        String value = text.trim();
        if (value.length() > maxWidth) {
            // 截半句交付比没有结论更危险：读的人看不出这句话被切过
            return Verdict.blocked("超位宽");
        }
        String phrase = hitClaimedAction(value, extraPhrases);
        if (phrase != null) {
            return Verdict.blocked("含未发生的动作结论");
        }
        String invented = firstInventedNumber(value, facts);
        if (invented != null) {
            return Verdict.blocked("含无法指认的数字 " + invented);
        }
        return Verdict.passed(value);
    }

    /** 只判完成态：适合回复草稿这类本来就要写未来动作的正文，位宽与数字由调用方自己管 */
    public static boolean claimsDone(String text, Collection<String> extraPhrases) {
        return text != null && hitClaimedAction(text, extraPhrases) != null;
    }

    private static String hitClaimedAction(String text, Collection<String> extraPhrases) {
        if (CLAIM_ADVERB.matcher(text).find() || CLAIM_ACTION.matcher(text).find()
                || CLAIM_DOC.matcher(text).find()) {
            return "claim";
        }
        if (extraPhrases != null) {
            for (String phrase : extraPhrases) {
                if (phrase != null && !phrase.isBlank() && text.contains(phrase)) {
                    return phrase;
                }
            }
        }
        return null;
    }

    private static String firstInventedNumber(String text, Collection<?> facts) {
        Set<BigDecimal> known = new LinkedHashSet<>();
        if (facts != null) {
            for (Object fact : facts) {
                addNumber(known, fact == null ? null : String.valueOf(fact));
            }
        }
        Matcher matcher = NUMBER.matcher(text);
        while (matcher.find()) {
            String token = matcher.group();
            if (isTimeWindow(text, matcher.end(), token)) {
                continue;
            }
            BigDecimal value = toDecimal(token);
            boolean traceable = value != null && (known.contains(value)
                    // 文本写「86%」而事实是 0.86 时是同一个数，按两种写法各认一次
                    || (isPercent(text, matcher.end()) && known.contains(value.movePointLeft(2))));
            if (!traceable) {
                return token;
            }
        }
        return null;
    }

    private static boolean isPercent(String text, int end) {
        return end < text.length() && (text.charAt(end) == '%' || text.charAt(end) == '％');
    }

    /** 「近 7 日」「3 个月」这类窗口描述不是本次事实里的量，按单位放行，超出窗口量级的仍要回查 */
    private static boolean isTimeWindow(String text, int end, String token) {
        String rest = text.substring(Math.min(end, text.length())).trim();
        for (String unit : WINDOW_UNITS) {
            if (rest.startsWith(unit)) {
                BigDecimal value = toDecimal(token);
                return value != null && value.compareTo(BigDecimal.valueOf(366)) <= 0;
            }
        }
        return false;
    }

    private static void addNumber(Set<BigDecimal> target, String raw) {
        if (raw == null || raw.isBlank()) {
            return;
        }
        Matcher matcher = NUMBER.matcher(raw);
        while (matcher.find()) {
            BigDecimal value = toDecimal(matcher.group());
            if (value != null) {
                target.add(value);
            }
        }
    }

    private static BigDecimal toDecimal(String token) {
        String normalized = token.replace(",", "").replace("，", "");
        if (normalized.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(normalized).stripTrailingZeros();
        } catch (NumberFormatException e) {
            // 「2026-12-07」这类带分隔的串会被取成多段，段本身仍是可比对的数字；解析不了就当无法指认
            return null;
        }
    }

    /**
     * 交付结论：passed 时 text 是要给前端的正文，blocked 时调用方把说明位换成固定句子并把原因落审计。
     */
    public record Verdict(String text, String blockedReason) {

        static Verdict passed(String text) {
            return new Verdict(text, null);
        }

        static Verdict blocked(String reason) {
            return new Verdict(null, reason);
        }

        public boolean passed() {
            return blockedReason == null;
        }
    }
}
