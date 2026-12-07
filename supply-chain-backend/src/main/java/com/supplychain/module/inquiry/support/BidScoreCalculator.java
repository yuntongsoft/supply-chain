package com.supplychain.module.inquiry.support;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.supplychain.module.inquiry.support.QuoteScoreCalculator.isValidPrice;
import static com.supplychain.module.inquiry.support.QuoteScoreCalculator.parseCycleDays;

/**
 * 评标七维打分：价格、可供率、供货周期、配送方式、质保、中标率、履约分归一化后加权，
 * 每个询价明细内独立排名。与多维比价报告的三维综合评分并存、不替换它——
 * 报告那一列的口径已经出过报表，这里多出的四维要能单独解释，所以各维度得分一并交出去。
 *
 * <p>归一化分两类：单价、供货周期、质保天数没有绝对好坏，按本组最优最差拉到 0~100；
 * 可供率、配送档位、中标率、履约分本身就是刻度，直接取值，不再参与组内相对化。
 *
 * @author supply-chain
 * @since 2026-12-06
 */
public final class BidScoreCalculator {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    /** 配送方式按「采购方还要不要自己出人出车」定档：运费已经含在报价里，按档位再加一次就是重复计价 */
    private static final Map<String, BigDecimal> DELIVERY_SCORE = Map.of(
            "DOOR_TO_DOOR", BigDecimal.valueOf(100),
            "LOGISTICS", BigDecimal.valueOf(80),
            "EXPRESS", BigDecimal.valueOf(60),
            "SELF_PICKUP", BigDecimal.valueOf(30));

    /** 质保字典（sys_dict_item 18）的两种天数写法 */
    private static final Pattern DAYS_CODE = Pattern.compile("DAYS_(\\d{1,3})");
    private static final Pattern YEAR_CODE = Pattern.compile("YEAR_(\\d{1,2})");

    private BidScoreCalculator() {
    }

    /** 参与评标的维度，声明顺序即面板分项得分的展示顺序 */
    public enum Dimension {

        PRICE("price", "价格"),
        SUPPLY("supply", "可供率"),
        CYCLE("cycle", "供货周期"),
        DELIVERY("delivery", "配送方式"),
        WARRANTY("warranty", "质保"),
        WIN_RATE("winRate", "历史中标率"),
        PERFORMANCE("performance", "履约评分");

        private final String code;
        private final String label;

        Dimension(String code, String label) {
            this.code = code;
            this.label = label;
        }

        public String getCode() {
            return code;
        }

        public String getLabel() {
            return label;
        }
    }

    /**
     * 维度权重。调整走代码而不留配置键：改一次权重就得重跑一遍采纳率基线，
     * 留一个随时能改的开关只会让前后两批指标失去可比性，而它本来就没有读取方。
     */
    public record Weights(Map<Dimension, BigDecimal> values) {

        public static final Weights DEFAULT = new Weights(Map.of(
                Dimension.PRICE, new BigDecimal("0.30"),
                Dimension.SUPPLY, new BigDecimal("0.20"),
                Dimension.CYCLE, new BigDecimal("0.15"),
                Dimension.DELIVERY, new BigDecimal("0.05"),
                Dimension.WARRANTY, new BigDecimal("0.10"),
                Dimension.WIN_RATE, new BigDecimal("0.10"),
                Dimension.PERFORMANCE, new BigDecimal("0.10")));

        public Weights {
            Map<Dimension, BigDecimal> copy = new EnumMap<>(Dimension.class);
            Objects.requireNonNull(values, "评标权重不能为空").forEach((key, weight) -> {
                if (key != null && weight != null && weight.signum() > 0) {
                    copy.put(key, weight);
                }
            });
            values = Collections.unmodifiableMap(copy);
        }

        public BigDecimal of(Dimension dimension) {
            return values.getOrDefault(dimension, BigDecimal.ZERO);
        }

        public Weights with(Dimension dimension, BigDecimal weight) {
            Map<Dimension, BigDecimal> copy = new EnumMap<>(values);
            copy.put(dimension, weight);
            return new Weights(copy);
        }
    }

    /** 一条待评报价行。demandQuantity 取询价明细的需求量，不是扣掉别家中标后的剩余量 */
    public record Candidate(
            String itemKey,
            int supplierIndex,
            Long quoteItemId,
            Long quoteId,
            Long supplierId,
            BigDecimal unitPrice,
            BigDecimal demandQuantity,
            BigDecimal maxSupplyQuantity,
            String supplyCycle,
            String deliveryMode,
            String warranty,
            BigDecimal winRate,
            BigDecimal performanceScore) {
    }

    /** 打分结果：dimensions 只含可用维度，缺数据的维度落在 missing 里供面板标注 */
    public record ScoredCandidate(
            Candidate candidate,
            int leadDays,
            Integer warrantyDays,
            BigDecimal score,
            int rank,
            Map<Dimension, BigDecimal> dimensions,
            List<Dimension> missing,
            boolean dataAbnormal,
            String reason) {

        public BigDecimal dimensionScore(Dimension dimension) {
            return dimensions.get(dimension);
        }
    }

    public static List<ScoredCandidate> score(List<Candidate> candidates) {
        return score(candidates, Weights.DEFAULT);
    }

    /**
     * 按 itemKey 分组打分排名，组内名次从 1 起；返回顺序即「明细先后 + 组内名次」。
     */
    public static List<ScoredCandidate> score(List<Candidate> candidates, Weights weights) {
        Map<String, List<Candidate>> grouped = new LinkedHashMap<>();
        for (Candidate candidate : candidates) {
            grouped.computeIfAbsent(candidate.itemKey(), k -> new ArrayList<>()).add(candidate);
        }
        List<ScoredCandidate> scored = new ArrayList<>(candidates.size());
        for (List<Candidate> group : grouped.values()) {
            scored.addAll(scoreGroup(group, weights));
        }
        return scored;
    }

    /**
     * 质保档位折天数：NONE 是供应商明确选了「不提供质保」，与没填不是一回事，
     * 前者按 0 天参与评分，后者只能算缺数据。字典新增写法时返回 null，该维度按缺失处理。
     */
    public static Integer warrantyDays(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        String key = code.trim().toUpperCase();
        if ("NONE".equals(key)) {
            return 0;
        }
        Matcher days = DAYS_CODE.matcher(key);
        if (days.matches()) {
            return Integer.parseInt(days.group(1));
        }
        Matcher years = YEAR_CODE.matcher(key);
        if (years.matches()) {
            return Integer.parseInt(years.group(1)) * 365;
        }
        return null;
    }

    private static List<ScoredCandidate> scoreGroup(List<Candidate> group, Weights weights) {
        RawBounds raw = rawBoundsOf(group);
        List<Parsed> parsed = new ArrayList<>(group.size());
        for (Candidate candidate : group) {
            parsed.add(dimsOf(candidate, raw));
        }
        ScoreBounds scores = scoreBoundsOf(parsed);

        List<ScoredCandidate> scored = new ArrayList<>(group.size());
        for (Parsed row : parsed) {
            BigDecimal total = weighted(row.dimensions(), weights);
            scored.add(new ScoredCandidate(row.candidate(), row.leadDays(), row.warrantyDays(),
                    total, 0, row.dimensions(), row.missing(), row.dataAbnormal(),
                    reason(row, total, scores)));
        }
        scored.sort(Comparator
                .comparingInt((ScoredCandidate s) -> s.dataAbnormal() ? 2 : s.score() == null ? 1 : 0)
                .thenComparing(ScoredCandidate::score, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparingInt(s -> s.candidate().supplierIndex()));

        List<ScoredCandidate> ranked = new ArrayList<>(scored.size());
        for (int i = 0; i < scored.size(); i++) {
            ScoredCandidate s = scored.get(i);
            ranked.add(new ScoredCandidate(s.candidate(), s.leadDays(), s.warrantyDays(), s.score(),
                    i + 1, s.dimensions(), s.missing(), s.dataAbnormal(), s.reason()));
        }
        return ranked;
    }

    private record Parsed(
            Candidate candidate,
            int leadDays,
            Integer warrantyDays,
            boolean dataAbnormal,
            Map<Dimension, BigDecimal> dimensions,
            List<Dimension> missing) {
    }

    private static Parsed dimsOf(Candidate candidate, RawBounds raw) {
        int leadDays = parseCycleDays(candidate.supplyCycle());
        Integer warranty = warrantyDays(candidate.warranty());
        boolean priceValid = isValidPrice(candidate.unitPrice());
        Map<Dimension, BigDecimal> dimensions = new EnumMap<>(Dimension.class);
        List<Dimension> missing = new ArrayList<>();

        if (!raw.hasValidPrice()) {
            missing.add(Dimension.PRICE);
        } else if (!priceValid) {
            // 单价非正不是「没填」而是填了个不可能的数，按 0 分计入而不是剔除后归一，否则异常行会跑得比谁都不差
            dimensions.put(Dimension.PRICE, BigDecimal.ZERO);
        } else {
            dimensions.put(Dimension.PRICE, QuoteScoreCalculator.priceScore(
                    candidate.unitPrice(), true, raw.minPrice(), raw.maxPrice(), true));
        }

        put(dimensions, missing, Dimension.SUPPLY,
                supplyScore(candidate.maxSupplyQuantity(), candidate.demandQuantity()));
        if (leadDays > 0 && raw.minCycle() != null) {
            dimensions.put(Dimension.CYCLE,
                    QuoteScoreCalculator.cycleScore(leadDays, raw.minCycle(), raw.maxCycle()));
        } else {
            missing.add(Dimension.CYCLE);
        }
        put(dimensions, missing, Dimension.DELIVERY, candidate.deliveryMode() == null ? null
                : DELIVERY_SCORE.get(candidate.deliveryMode().trim().toUpperCase()));
        if (warranty != null && raw.minWarranty() != null) {
            dimensions.put(Dimension.WARRANTY, span(BigDecimal.valueOf(warranty),
                    BigDecimal.valueOf(raw.minWarranty()), BigDecimal.valueOf(raw.maxWarranty())));
        } else {
            missing.add(Dimension.WARRANTY);
        }
        put(dimensions, missing, Dimension.WIN_RATE, clamp(candidate.winRate()));
        put(dimensions, missing, Dimension.PERFORMANCE, candidate.performanceScore() == null ? null
                : clamp(QuoteScoreCalculator.performanceScore(candidate.performanceScore())));

        return new Parsed(candidate, leadDays, warranty, raw.hasValidPrice() && !priceValid,
                dimensions, missing);
    }

    private static void put(Map<Dimension, BigDecimal> dimensions, List<Dimension> missing,
                            Dimension dimension, BigDecimal score) {
        if (score == null) {
            missing.add(dimension);
        } else {
            dimensions.put(dimension, score);
        }
    }

    /**
     * 可供率 = 本行可供量对本次需求量的覆盖比例，封顶 100：供得上就是供得上，
     * 多报的量会不会真到货不该由评分奖励
     */
    private static BigDecimal supplyScore(BigDecimal maxSupply, BigDecimal demand) {
        if (maxSupply == null || demand == null || demand.signum() <= 0) {
            return null;
        }
        if (maxSupply.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        return maxSupply.min(demand).divide(demand, 4, RoundingMode.HALF_UP).multiply(HUNDRED)
                .min(HUNDRED);
    }

    /** 组内极值拉开差距才算「最优」，否则独此一家时「价格最低」是句假话 */
    private static boolean isTop(Map<Dimension, BigDecimal> dimensions, ScoreBounds bounds, Dimension dimension) {
        BigDecimal value = dimensions.get(dimension);
        BigDecimal best = bounds.max().get(dimension);
        BigDecimal worst = bounds.min().get(dimension);
        return value != null && best != null && value.compareTo(best) == 0 && best.compareTo(worst) != 0;
    }

    private static String reason(Parsed row, BigDecimal total, ScoreBounds bounds) {
        List<String> parts = new ArrayList<>();
        if (row.dataAbnormal()) {
            parts.add("单价缺失或非正，本行数据异常已置底");
        }
        if (total == null) {
            parts.add("没有任何可评维度，未参与得分排名");
            return String.join("；", parts);
        }
        Map<Dimension, BigDecimal> dimensions = row.dimensions();
        if (isTop(dimensions, bounds, Dimension.PRICE)) {
            parts.add("本品行价格最低");
        }
        BigDecimal supply = dimensions.get(Dimension.SUPPLY);
        if (supply != null && supply.compareTo(HUNDRED) < 0) {
            parts.add(String.format("可供量只能覆盖本次需求的 %.0f%%", supply.doubleValue()));
        } else if (isTop(dimensions, bounds, Dimension.SUPPLY)) {
            parts.add("可供量覆盖本次需求");
        }
        if (isTop(dimensions, bounds, Dimension.CYCLE)) {
            parts.add("供货周期最短");
        }
        if (isTop(dimensions, bounds, Dimension.DELIVERY)) {
            parts.add("配送方式最省力");
        }
        if (isTop(dimensions, bounds, Dimension.WARRANTY)) {
            parts.add("质保期最长");
        }
        if (isTop(dimensions, bounds, Dimension.WIN_RATE)) {
            parts.add("历史中标率最高");
        }
        if (isTop(dimensions, bounds, Dimension.PERFORMANCE)) {
            parts.add("履约评分最好");
        }
        if (parts.isEmpty()) {
            return row.missing().isEmpty() ? "各维度与本组最优持平" : missingSentence(row, "各维度与本组最优持平");
        }
        String head = String.join("、", parts);
        return row.missing().isEmpty() ? head : missingSentence(row, head);
    }

    private static String missingSentence(Parsed row, String head) {
        List<String> labels = new ArrayList<>(row.missing().size());
        for (Dimension dimension : row.missing()) {
            labels.add(dimension.getLabel());
        }
        return head + "；" + String.join("、", labels) + "无数据，未参与评分，权重已按其余维度归一";
    }

    private static BigDecimal weighted(Map<Dimension, BigDecimal> dimensions, Weights weights) {
        BigDecimal numerator = BigDecimal.ZERO;
        BigDecimal denominator = BigDecimal.ZERO;
        for (Map.Entry<Dimension, BigDecimal> entry : dimensions.entrySet()) {
            BigDecimal weight = weights.of(entry.getKey());
            if (weight.signum() <= 0) {
                continue;
            }
            numerator = numerator.add(weight.multiply(entry.getValue()));
            denominator = denominator.add(weight);
        }
        return denominator.signum() <= 0 ? null : numerator.divide(denominator, 2, RoundingMode.HALF_UP);
    }

    private record RawBounds(
            BigDecimal minPrice,
            BigDecimal maxPrice,
            boolean hasValidPrice,
            Integer minCycle,
            Integer maxCycle,
            Integer minWarranty,
            Integer maxWarranty) {
    }

    private static RawBounds rawBoundsOf(List<Candidate> group) {
        BigDecimal minPrice = null;
        BigDecimal maxPrice = null;
        boolean hasValidPrice = false;
        Integer minCycle = null;
        Integer maxCycle = null;
        Integer minWarranty = null;
        Integer maxWarranty = null;
        for (Candidate candidate : group) {
            if (isValidPrice(candidate.unitPrice())) {
                hasValidPrice = true;
                minPrice = min(minPrice, candidate.unitPrice());
                maxPrice = max(maxPrice, candidate.unitPrice());
            }
            int leadDays = parseCycleDays(candidate.supplyCycle());
            if (leadDays > 0) {
                minCycle = min(minCycle, leadDays);
                maxCycle = max(maxCycle, leadDays);
            }
            Integer warranty = warrantyDays(candidate.warranty());
            if (warranty != null) {
                minWarranty = min(minWarranty, warranty);
                maxWarranty = max(maxWarranty, warranty);
            }
        }
        return new RawBounds(minPrice, maxPrice, hasValidPrice, minCycle, maxCycle, minWarranty, maxWarranty);
    }

    private record ScoreBounds(Map<Dimension, BigDecimal> max, Map<Dimension, BigDecimal> min) {
    }

    /**
     * 极值取在归一化之后的得分上而不是原始值上：理由句要说的是「这一维谁最好」，
     * 而供货周期短、质保长都是高分，取原始极值会把方向反着说
     */
    private static ScoreBounds scoreBoundsOf(List<Parsed> parsed) {
        Map<Dimension, BigDecimal> max = new EnumMap<>(Dimension.class);
        Map<Dimension, BigDecimal> min = new EnumMap<>(Dimension.class);
        for (Parsed row : parsed) {
            row.dimensions().forEach((dimension, value) -> {
                max.put(dimension, max(max.get(dimension), value));
                min.put(dimension, min(min.get(dimension), value));
            });
        }
        return new ScoreBounds(max, min);
    }

    private static BigDecimal span(BigDecimal value, BigDecimal min, BigDecimal max) {
        if (max.compareTo(min) == 0) {
            return HUNDRED;
        }
        return value.subtract(min).divide(max.subtract(min), 4, RoundingMode.HALF_UP).multiply(HUNDRED)
                .setScale(2, RoundingMode.HALF_UP);
    }

    /** win_rate 与 performance_score 的列宽都容得下越界值（decimal(5,2) / decimal(3,1)），越界按上限截而不是让总分超 100 */
    private static BigDecimal clamp(BigDecimal value) {
        if (value == null) {
            return null;
        }
        if (value.signum() < 0) {
            return BigDecimal.ZERO;
        }
        return value.min(HUNDRED);
    }

    private static BigDecimal min(BigDecimal a, BigDecimal b) {
        return a == null ? b : a.min(b);
    }

    private static BigDecimal max(BigDecimal a, BigDecimal b) {
        return a == null ? b : a.max(b);
    }

    private static Integer min(Integer a, int b) {
        return a == null ? b : Math.min(a, b);
    }

    private static Integer max(Integer a, int b) {
        return a == null ? b : Math.max(a, b);
    }
}
