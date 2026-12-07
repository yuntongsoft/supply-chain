package com.supplychain.module.inquiry.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.enums.SupplierTypeEnum;
import com.supplychain.common.util.QuantileUtil;
import com.supplychain.module.inquiry.dto.SupplierResponseSampleDTO;
import com.supplychain.module.inquiry.dto.SupplierShortlistDTO;
import com.supplychain.module.inquiry.mapper.QuoteMapper;
import com.supplychain.module.product.entity.Product;
import com.supplychain.module.product.entity.ProductSupplierBinding;
import com.supplychain.module.product.mapper.ProductMapper;
import com.supplychain.module.product.mapper.ProductSupplierBindingMapper;
import com.supplychain.module.supplier.entity.Supplier;
import com.supplychain.module.supplier.mapper.SupplierMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 询价供应商名单与报价截止日：主供/备选绑定定推荐位，截止日取同类目历史报价响应时长的 P90，
 * 样本不足退回询价有效期的默认天数。
 * 全程不调模型、不落 ai_task_log——它是既有绑定关系与既有报价行的算法结论，
 * 拿 AI 总开关关掉它就等于用 AI 开关关掉建单功能。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SupplierShortlistSupport {

    /** 响应时长只回看这些天：更早的报价节奏反映的是当时的人手与品类，拿来定今天的截止日会偏 */
    private static final int LOOKBACK_DAYS = 180;

    /** 脏值上限按 30 天折成分钟：超过的多是事后补录或整单挂起后一次性提交 */
    private static final long MAX_RESPONSE_MINUTES = 30L * 24 * 60;

    /** 样本不足时退回 inquiry_order.valid_days 的库默认值，与建单默认保持一致 */
    private static final int DEFAULT_VALID_DAYS = 7;

    private static final String BASIS_P90 = "P90";

    private static final String BASIS_DEFAULT = "DEFAULT";

    private static final BigDecimal SIXTY = BigDecimal.valueOf(60);

    private static final BigDecimal DAY_MINUTES = BigDecimal.valueOf(24 * 60);

    private final ProductSupplierBindingMapper productSupplierBindingMapper;
    private final ProductMapper productMapper;
    private final SupplierMapper supplierMapper;
    private final QuoteMapper quoteMapper;

    public SupplierShortlistDTO build(List<Long> productIds) {
        return build(productIds, LocalDateTime.now());
    }

    /** now 由外面给死：截止日要向上取整到整点，没有固定基准就断言不出确切时刻 */
    SupplierShortlistDTO build(List<Long> productIds, LocalDateTime now) {
        List<Long> ids = productIds == null ? List.of()
                : productIds.stream().filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) {
            return SupplierShortlistDTO.builder().productCount(0).productsWithoutBinding(0)
                    .suppliers(List.of()).build();
        }

        List<ProductSupplierBinding> bindings = productSupplierBindingMapper.selectList(
                new LambdaQueryWrapper<ProductSupplierBinding>()
                        .in(ProductSupplierBinding::getProductId, ids)
                        .eq(ProductSupplierBinding::getStatus, StatusEnum.CommontStatus.ENABLED.getValue()));
        Set<Long> boundProducts = new LinkedHashSet<>();
        Set<Long> candidateSupplierIds = new LinkedHashSet<>();
        for (ProductSupplierBinding binding : bindings) {
            boundProducts.add(binding.getProductId());
            candidateSupplierIds.add(binding.getSupplierId());
        }

        Map<Long, Supplier> supplierById = suppliers(candidateSupplierIds);
        Map<Long, Map<Long, List<Long>>> responses = responses(categories(ids), candidateSupplierIds, now);

        List<Candidate> pool = candidates(bindings, supplierById, responses, ids.size());
        markRecommended(pool, boundProducts);
        pool.sort(Candidate.SUGGESTED_ORDER);

        SuggestedDeadline deadline = deadline(pool, now);
        return SupplierShortlistDTO.builder()
                .productCount(ids.size())
                .productsWithoutBinding(ids.size() - boundProducts.size())
                .suppliers(pool.stream().map(this::suggestionOf).toList())
                .deadline(deadline.at())
                .deadlineBasis(deadline.basis())
                .deadlineSupplierName(deadline.supplierName())
                .deadlineSamples(deadline.samples())
                .deadlineNote(deadline.note())
                .build();
    }

    /** 档案查不到通常是被删了但绑定没停，名单仍要出现这家，否则采购员以为绑定丢了 */
    private Map<Long, Supplier> suppliers(Set<Long> supplierIds) {
        if (supplierIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, Supplier> byId = new LinkedHashMap<>();
        for (Supplier supplier : supplierMapper.selectBatchIds(supplierIds)) {
            byId.put(supplier.getId(), supplier);
        }
        for (Long supplierId : supplierIds) {
            if (!byId.containsKey(supplierId)) {
                log.warn("[询价名单] 供应商 {} 有启用中的绑定但档案已不存在", supplierId);
            }
        }
        return byId;
    }

    private Set<Long> categories(List<Long> productIds) {
        Set<Long> categoryIds = new LinkedHashSet<>();
        for (Product product : productMapper.selectBatchIds(productIds)) {
            if (product.getCategoryId() != null) {
                categoryIds.add(product.getCategoryId());
            }
        }
        return categoryIds;
    }

    /**
     * 每个类目一次查询：跨类目的同一次报价要各算一个样本（类目口径就是「做过这类货多久回」），
     * 但同一类目内一张询价单只能算一次，所以 SQL 用 EXISTS 半连接，这里再按 (供应商, 询价单) 兜一道去重。
     *
     * @return 类目 ID → 供应商 ID → 每次响应的分钟数
     */
    private Map<Long, Map<Long, List<Long>>> responses(Set<Long> categoryIds, Set<Long> supplierIds,
                                                       LocalDateTime now) {
        Map<Long, Map<Long, List<Long>>> byCategory = new LinkedHashMap<>();
        if (categoryIds.isEmpty() || supplierIds.isEmpty()) {
            return byCategory;
        }
        LocalDateTime since = now.minusDays(LOOKBACK_DAYS);
        for (Long categoryId : categoryIds) {
            Map<Long, Map<Long, Long>> oncePerInquiry = new LinkedHashMap<>();
            for (SupplierResponseSampleDTO sample : quoteMapper.selectResponseSamples(since, supplierIds, categoryId)) {
                Long minutes = minutesOf(sample);
                if (minutes != null && sample.getSupplierId() != null && sample.getInquiryId() != null) {
                    oncePerInquiry.computeIfAbsent(sample.getSupplierId(), key -> new LinkedHashMap<>())
                            .putIfAbsent(sample.getInquiryId(), minutes);
                }
            }
            Map<Long, List<Long>> bySupplier = new LinkedHashMap<>();
            oncePerInquiry.forEach((supplierId, minutes) -> bySupplier.put(supplierId, new ArrayList<>(minutes.values())));
            byCategory.put(categoryId, bySupplier);
        }
        return byCategory;
    }

    /** ≤0 与超过 30 天都是脏值：脏样本既不参与 P90，也不计入样本数 */
    private Long minutesOf(SupplierResponseSampleDTO sample) {
        if (sample.getInquiryCreateTime() == null || sample.getSubmitTime() == null) {
            return null;
        }
        long minutes = Duration.between(sample.getInquiryCreateTime(), sample.getSubmitTime()).toMinutes();
        return minutes > 0 && minutes <= MAX_RESPONSE_MINUTES ? minutes : null;
    }

    private List<Candidate> candidates(List<ProductSupplierBinding> bindings, Map<Long, Supplier> supplierById,
                                       Map<Long, Map<Long, List<Long>>> responses, int productTotal) {
        Map<Long, Candidate> byId = new LinkedHashMap<>();
        for (ProductSupplierBinding binding : bindings) {
            byId.computeIfAbsent(binding.getSupplierId(),
                    id -> new Candidate(id, supplierById.get(id), productTotal)).accept(binding);
        }
        List<Candidate> pool = new ArrayList<>(byId.size());
        byId.values().forEach(candidate -> {
            candidate.applyResponse(responses);
            pool.add(candidate);
        });
        return pool;
    }

    /**
     * 推荐位是「盖住本次全部商品的最小集合」，不是「所有有绑定的供应商」：
     * 先按主供覆盖贪心，主供盖不住的商品再用备选补，一家盖得多的供应商比两家盖得少的更好请。
     */
    private void markRecommended(List<Candidate> pool, Set<Long> products) {
        Set<Long> uncovered = new LinkedHashSet<>(products);
        recommend(pool, uncovered, true);
        recommend(pool, uncovered, false);
    }

    private void recommend(List<Candidate> pool, Set<Long> uncovered, boolean primaryOnly) {
        while (!uncovered.isEmpty()) {
            Candidate best = null;
            int bestCover = 0;
            for (Candidate candidate : pool) {
                if (candidate.recommended || !candidate.enabled) {
                    continue;
                }
                int cover = covered(candidate.productSet(primaryOnly), uncovered);
                if (cover > bestCover) {
                    best = candidate;
                    bestCover = cover;
                }
            }
            if (best == null) {
                return;
            }
            best.recommended = true;
            uncovered.removeAll(best.productSet(primaryOnly));
        }
    }

    private int covered(Set<Long> candidateProducts, Set<Long> uncovered) {
        int count = 0;
        for (Long productId : uncovered) {
            if (candidateProducts.contains(productId)) {
                count++;
            }
        }
        return count;
    }

    /**
     * 截止日由推荐位里最慢的那家决定：让快的一家等慢的一家是常态，反过来就会把慢供应商挤出局。
     * 一家达标样本都没有时退回默认有效期，并把「样本不足」写在说明里而不是藏起来。
     */
    private SuggestedDeadline deadline(List<Candidate> pool, LocalDateTime now) {
        Candidate slowest = null;
        for (Candidate candidate : pool) {
            if (!candidate.recommended || candidate.p90Minutes == null) {
                continue;
            }
            if (slowest == null || candidate.p90Minutes > slowest.p90Minutes) {
                slowest = candidate;
            }
        }
        if (slowest != null) {
            LocalDateTime at = roundUpToHour(now.plusMinutes(slowest.p90Minutes));
            return new SuggestedDeadline(at, BASIS_P90, slowest.supplierName, slowest.samples,
                    "按 " + slowest.supplierName + " 最近 " + LOOKBACK_DAYS + " 天同类目的报价响应 P90（"
                            + slowest.samples + " 次）建议");
        }
        // 说明句讲的是推荐供应商凑不够样本，样本数也只能按推荐位报，否则「不足 3 次」会配上一个 ≥3 的数
        int scanned = 0;
        for (Candidate candidate : pool) {
            if (candidate.recommended) {
                scanned = Math.max(scanned, candidate.samples);
            }
        }
        String note = scanned > 0
                ? "推荐供应商同类目历史报价只有 " + scanned + " 次，不足 " + QuantileUtil.MIN_SAMPLES
                        + " 次，按询价有效期默认 " + DEFAULT_VALID_DAYS + " 天"
                : "推荐供应商没有可比对的同类目历史报价，按询价有效期默认 " + DEFAULT_VALID_DAYS + " 天";
        return new SuggestedDeadline(roundUpToHour(now.plusDays(DEFAULT_VALID_DAYS)), BASIS_DEFAULT, null,
                scanned, note);
    }

    /** 向上取整到整点：给到 14:23 这种分钟数只会让人按分钟卡，反而更容易被擦线超时 */
    private LocalDateTime roundUpToHour(LocalDateTime time) {
        LocalDateTime hour = time.truncatedTo(ChronoUnit.HOURS);
        return hour.equals(time) ? time : hour.plusHours(1);
    }

    private SupplierShortlistDTO.SupplierSuggestion suggestionOf(Candidate candidate) {
        return SupplierShortlistDTO.SupplierSuggestion.builder()
                .supplierId(candidate.supplierId)
                .supplierName(candidate.supplierName)
                .enabled(candidate.enabled)
                .primaryProducts(candidate.primaryProducts.size())
                .coveredProducts(candidate.products.size())
                .maxSupplyCycleDays(candidate.maxSupplyCycleDays)
                .winRate(candidate.winRate)
                .performanceScore(candidate.performanceScore)
                .responseP90Minutes(candidate.p90Minutes)
                .responseSamples(candidate.samples)
                .recommended(candidate.recommended)
                .reasons(reasonsOf(candidate))
                .build();
    }

    /** 理由只陈述取得到数据的项，采购员据此增删勾选，不需要知道规则是怎么排权重 */
    private List<String> reasonsOf(Candidate candidate) {
        List<String> reasons = new ArrayList<>(6);
        if (!candidate.enabled) {
            reasons.add("供应商已禁用，但启用中的绑定仍会让它收到本次询价");
        }
        if (!candidate.primaryProducts.isEmpty()) {
            reasons.add("主供 " + candidate.primaryProducts.size() + "/" + candidate.productTotal + " 个商品");
        }
        if (candidate.primaryProducts.size() < candidate.products.size()) {
            reasons.add("另有 " + (candidate.products.size() - candidate.primaryProducts.size()) + " 个商品是备选");
        }
        if (candidate.maxSupplyCycleDays != null) {
            reasons.add("绑定里最长供货周期 " + candidate.maxSupplyCycleDays + " 天");
        }
        if (candidate.p90Minutes != null) {
            reasons.add("历史响应 P90 " + humanDuration(candidate.p90Minutes) + "（" + candidate.samples + " 次）");
        } else if (candidate.samples > 0) {
            reasons.add("历史报价仅 " + candidate.samples + " 次，不足以取响应时长");
        }
        if (candidate.winRate != null && candidate.winRate.signum() > 0) {
            reasons.add("中标率 " + plain(candidate.winRate) + "%");
        }
        if (candidate.performanceScore != null) {
            reasons.add("履约评分 " + plain(candidate.performanceScore) + "/5");
        }
        return reasons;
    }

    private String humanDuration(long minutes) {
        if (minutes < 60) {
            return minutes + " 分钟";
        }
        BigDecimal value = BigDecimal.valueOf(minutes);
        if (minutes < 24 * 60) {
            return plain(value.divide(SIXTY, 1, RoundingMode.HALF_UP)) + " 小时";
        }
        return plain(value.divide(DAY_MINUTES, 1, RoundingMode.HALF_UP)) + " 天";
    }

    private String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    /** 一个候选供应商在名单里的一切：绑定集合定推荐位，其余字段只进理由 */
    private static final class Candidate {

        /** 推荐位在前，其余按覆盖面与档案表现排，让「该请谁」一眼看到头 */
        private static final Comparator<Candidate> SUGGESTED_ORDER = Comparator
                .comparing((Candidate candidate) -> !candidate.recommended)
                .thenComparingInt(candidate -> -candidate.products.size())
                .thenComparingInt(candidate -> -candidate.primaryProducts.size())
                .thenComparing(candidate -> candidate.performanceScore,
                        Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(candidate -> candidate.winRate, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(candidate -> candidate.p90Minutes, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(candidate -> candidate.supplierName);

        private final Long supplierId;
        private final String supplierName;
        private final boolean enabled;
        private final BigDecimal winRate;
        private final BigDecimal performanceScore;
        private final int productTotal;
        private final Set<Long> products = new LinkedHashSet<>();
        private final Set<Long> primaryProducts = new LinkedHashSet<>();

        private Integer maxSupplyCycleDays;
        private Long p90Minutes;
        private int samples;
        private boolean recommended;

        Candidate(Long supplierId, Supplier supplier, int productTotal) {
            this.supplierId = supplierId;
            this.productTotal = productTotal;
            this.supplierName = supplier == null || supplier.getSupplierName() == null
                    ? "供应商" + supplierId : supplier.getSupplierName();
            this.enabled = supplier != null
                    && StatusEnum.CommontStatus.ENABLED.getValue().equals(supplier.getStatus());
            this.winRate = supplier == null ? null : supplier.getWinRate();
            this.performanceScore = supplier == null ? null : supplier.getPerformanceScore();
        }

        void accept(ProductSupplierBinding binding) {
            products.add(binding.getProductId());
            if (SupplierTypeEnum.MAIN_SUPPLIER.getCode().equals(binding.getSupplierType())) {
                primaryProducts.add(binding.getProductId());
            }
            Integer cycle = binding.getSupplyCycle();
            if (cycle != null && (maxSupplyCycleDays == null || cycle > maxSupplyCycleDays)) {
                maxSupplyCycleDays = cycle;
            }
        }

        /** 跨类目取最慢：本次要的商品可能分属几类目，一家供应商在慢类目上的响应才决定截止日 */
        void applyResponse(Map<Long, Map<Long, List<Long>>> responses) {
            Long slowest = null;
            int slowestSamples = 0;
            int widest = 0;
            for (Map<Long, List<Long>> bySupplier : responses.values()) {
                List<Long> group = bySupplier.get(supplierId);
                if (group == null) {
                    continue;
                }
                widest = Math.max(widest, group.size());
                Long p90 = QuantileUtil.p90(group);
                if (p90 != null && (slowest == null || p90 > slowest)) {
                    slowest = p90;
                    slowestSamples = group.size();
                }
            }
            p90Minutes = slowest;
            // 取到 P90 时报的是那一组的样本数；一组都不够 3 条时报最宽的那组，好说明差几条
            samples = slowest == null ? widest : slowestSamples;
        }

        /** 本次商品里该供应商有启用绑定的部分；primaryOnly 时只算主供 */
        Set<Long> productSet(boolean primaryOnly) {
            return primaryOnly ? primaryProducts : products;
        }
    }

    private record SuggestedDeadline(LocalDateTime at, String basis, String supplierName, int samples, String note) {
    }
}
