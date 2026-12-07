package com.supplychain.module.purchase.support;

import com.supplychain.module.purchase.entity.ReplenishmentPolicy;
import com.supplychain.module.purchase.entity.ReplenishmentSuggestion;
import com.supplychain.module.purchase.support.ReplenishmentDemandSupport.StoreProductKey;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 补货策略取数与忽略冷却判定。范围优先级固定为 商品 > 分类 > 门店 > 全局，
 * 命中哪一行就整行生效，不逐字段向下继承：否则「商品级只想改复核周期」会静默继承
 * 门店级的最小起订量，管理员在页面上看到的和系统实际用的不是同一套参数。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Component
public class ReplenishmentPolicySupport {

    public static final int DEFAULT_LOOKBACK_DAYS = 28;

    public static final int DEFAULT_REVIEW_DAYS = 7;

    public static final BigDecimal DEFAULT_SERVICE_LEVEL = new BigDecimal("90");

    public static final int DEFAULT_COOLDOWN_DAYS = 7;

    private static final int SCOPE_GLOBAL = 0;

    private static final int SCOPE_STORE = 1;

    private static final int SCOPE_CATEGORY = 2;

    private static final int SCOPE_PRODUCT = 3;

    /**
     * @param storeId    当前门店
     * @param productId  当前商品
     * @param categoryId 商品的分类，为空时分类级策略不参与匹配
     */
    public EffectivePolicy resolve(List<ReplenishmentPolicy> policies, Long storeId, Long productId, Long categoryId) {
        ReplenishmentPolicy global = null;
        ReplenishmentPolicy store = null;
        ReplenishmentPolicy category = null;
        ReplenishmentPolicy product = null;
        if (policies != null) {
            for (ReplenishmentPolicy policy : policies) {
                if (policy == null || !enabled(policy)) {
                    continue;
                }
                Integer scopeType = policy.getScopeType();
                if (scopeType == null) {
                    continue;
                }
                switch (scopeType) {
                    case SCOPE_GLOBAL -> global = global == null ? policy : global;
                    case SCOPE_STORE -> store = matches(policy, storeId) ? policy : store;
                    case SCOPE_CATEGORY -> category = matches(policy, categoryId) ? policy : category;
                    case SCOPE_PRODUCT -> product = matches(policy, productId) ? policy : product;
                    default -> {
                    }
                }
            }
        }
        ReplenishmentPolicy chosen = product != null ? product
                : category != null ? category
                : store != null ? store
                : global;
        if (chosen == null) {
            return new EffectivePolicy(DEFAULT_LOOKBACK_DAYS, DEFAULT_REVIEW_DAYS, DEFAULT_SERVICE_LEVEL,
                    null, DEFAULT_COOLDOWN_DAYS);
        }
        return new EffectivePolicy(
                positive(chosen.getLookbackDays(), DEFAULT_LOOKBACK_DAYS),
                nonNegative(chosen.getReviewDays(), DEFAULT_REVIEW_DAYS),
                chosen.getServiceLevel() == null ? DEFAULT_SERVICE_LEVEL : chosen.getServiceLevel(),
                chosen.getMinOrderQty(),
                positive(chosen.getIgnoreCooldownDays(), DEFAULT_COOLDOWN_DAYS));
    }

    /**
     * 冷却判定只看 ignored_until：它已经等于忽略时间加当次冷却天数，再叠一层 update_time
     * 会让「改过备注」也延长冷却，店长看到的消失天数就对不上页面上的日期。
     *
     * @param ignored 已忽略的建议行，状态过滤由调用方的查询负责
     * @param asOf    本次计算的基准日，冷却到期日等于基准日时允许重新生成
     */
    public Set<StoreProductKey> coolingDown(List<ReplenishmentSuggestion> ignored, LocalDate asOf) {
        Set<StoreProductKey> cooling = new HashSet<>();
        if (ignored == null || asOf == null) {
            return cooling;
        }
        for (ReplenishmentSuggestion row : ignored) {
            if (row == null || row.getStoreId() == null || row.getProductId() == null
                    || row.getIgnoredUntil() == null) {
                continue;
            }
            if (row.getIgnoredUntil().isAfter(asOf)) {
                cooling.add(new StoreProductKey(row.getStoreId(), row.getProductId()));
            }
        }
        return cooling;
    }

    private static boolean enabled(ReplenishmentPolicy policy) {
        return policy.getEnabled() == null || policy.getEnabled() == 1;
    }

    private static boolean matches(ReplenishmentPolicy policy, Long scopeId) {
        return scopeId != null && scopeId.equals(policy.getScopeId());
    }

    private static int positive(Integer value, int fallback) {
        return value == null || value <= 0 ? fallback : value;
    }

    private static int nonNegative(Integer value, int fallback) {
        return value == null || value < 0 ? fallback : value;
    }

    /** 范围解析结果，四个数值字段已补齐默认值；{@code minOrderQty} 为空表示不按起订量取整 */
    public record EffectivePolicy(int lookbackDays, int reviewDays, BigDecimal serviceLevel,
                                  BigDecimal minOrderQty, int ignoreCooldownDays) {
    }
}
