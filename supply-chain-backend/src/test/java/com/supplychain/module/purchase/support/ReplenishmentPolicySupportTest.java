package com.supplychain.module.purchase.support;

import com.supplychain.module.purchase.entity.ReplenishmentPolicy;
import com.supplychain.module.purchase.entity.ReplenishmentSuggestion;
import com.supplychain.module.purchase.support.ReplenishmentDemandSupport.StoreProductKey;
import com.supplychain.module.purchase.support.ReplenishmentPolicySupport.EffectivePolicy;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 策略优先级与冷却判定：更具体的范围整行覆盖上级，不逐字段继承；冷却只看 ignored_until
 *
 * @author supply-chain
 * @since 2026-12-07
 */
class ReplenishmentPolicySupportTest {

    private static final LocalDate AS_OF = LocalDate.of(2026, 12, 7);

    private static final long STORE = 1L;

    private static final long PRODUCT = 100L;

    private static final long CATEGORY = 9L;

    private final ReplenishmentPolicySupport support = new ReplenishmentPolicySupport();

    @Test
    void moreSpecificScopeReplacesTheWholeRow() {
        List<ReplenishmentPolicy> policies = List.of(
                policy(0, 0L, 28, 7, "90", null, 7),
                policy(1, STORE, 30, 5, "90", new BigDecimal("6"), 3),
                policy(2, CATEGORY, 35, 4, "95", new BigDecimal("8"), 5),
                policy(3, PRODUCT, 40, 3, "95", new BigDecimal("12"), 10));

        EffectivePolicy product = support.resolve(policies, STORE, PRODUCT, CATEGORY);
        assertEquals(40, product.lookbackDays());
        assertEquals(3, product.reviewDays());
        assertEquals(12, product.minOrderQty().intValue());
        assertEquals(10, product.ignoreCooldownDays());

        EffectivePolicy category = support.resolve(policies, STORE, 101L, CATEGORY);
        assertEquals(35, category.lookbackDays());
        assertEquals(8, category.minOrderQty().intValue());

        EffectivePolicy store = support.resolve(policies, STORE, 101L, null);
        assertEquals(30, store.lookbackDays());

        EffectivePolicy global = support.resolve(policies, 999L, 101L, null);
        assertEquals(28, global.lookbackDays());
    }

    @Test
    void nullMinOrderOnSpecificRowDoesNotInheritFromGlobal() {
        List<ReplenishmentPolicy> policies = List.of(
                policy(0, 0L, 28, 7, "90", new BigDecimal("10"), 7),
                policy(3, PRODUCT, 40, 7, "90", null, 7));

        assertNull(support.resolve(policies, STORE, PRODUCT, null).minOrderQty());
    }

    @Test
    void categoryPolicyIsIgnoredWhenProductHasNoCategory() {
        List<ReplenishmentPolicy> policies = List.of(
                policy(0, 0L, 28, 7, "90", null, 7),
                policy(2, CATEGORY, 35, 4, "95", null, 5));

        assertEquals(28, support.resolve(policies, STORE, PRODUCT, null).lookbackDays());
    }

    @Test
    void disabledRowFallsBackToParentScope() {
        ReplenishmentPolicy disabled = policy(3, PRODUCT, 40, 3, "95", null, 10);
        disabled.setEnabled(0);
        List<ReplenishmentPolicy> policies = List.of(
                policy(0, 0L, 28, 7, "90", null, 7), disabled);

        assertEquals(28, support.resolve(policies, STORE, PRODUCT, null).lookbackDays());
    }

    @Test
    void missingPoliciesUseDocumentedDefaults() {
        EffectivePolicy policy = support.resolve(List.of(), STORE, PRODUCT, CATEGORY);

        assertEquals(ReplenishmentPolicySupport.DEFAULT_LOOKBACK_DAYS, policy.lookbackDays());
        assertEquals(ReplenishmentPolicySupport.DEFAULT_REVIEW_DAYS, policy.reviewDays());
        assertEquals(0, policy.serviceLevel().compareTo(new BigDecimal("90")));
        assertNull(policy.minOrderQty());
        assertEquals(ReplenishmentPolicySupport.DEFAULT_COOLDOWN_DAYS, policy.ignoreCooldownDays());
    }

    @Test
    void cooldownComparesOnlyTheIgnoredUntilDate() {
        Set<StoreProductKey> cooling = support.coolingDown(List.of(
                ignored(AS_OF.plusDays(1)),
                ignored(AS_OF),
                ignored(AS_OF.minusDays(1))), AS_OF);

        assertTrue(cooling.contains(new StoreProductKey(STORE, PRODUCT)));
        assertEquals(1, cooling.size());
        assertFalse(support.coolingDown(List.of(ignored(null)), AS_OF).contains(key()));
    }

    private static StoreProductKey key() {
        return new StoreProductKey(STORE, PRODUCT);
    }

    private static ReplenishmentSuggestion ignored(LocalDate until) {
        ReplenishmentSuggestion row = new ReplenishmentSuggestion();
        row.setStoreId(STORE);
        row.setProductId(PRODUCT);
        row.setIgnoredUntil(until);
        return row;
    }

    private static ReplenishmentPolicy policy(int scopeType, long scopeId, int lookback, int review,
                                              String serviceLevel, BigDecimal minOrderQty, int cooldown) {
        ReplenishmentPolicy policy = new ReplenishmentPolicy();
        policy.setScopeType(scopeType);
        policy.setScopeId(scopeId);
        policy.setLookbackDays(lookback);
        policy.setReviewDays(review);
        policy.setServiceLevel(new BigDecimal(serviceLevel));
        policy.setMinOrderQty(minOrderQty);
        policy.setIgnoreCooldownDays(cooldown);
        policy.setEnabled(1);
        return policy;
    }
}
