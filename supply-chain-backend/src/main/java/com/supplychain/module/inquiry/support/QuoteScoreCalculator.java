package com.supplychain.module.inquiry.support;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 询价报价综合评分计算，价格、履约、交期三维加权
 *
 * @author supply-chain
 * @since 2026-11-05
 */
public final class QuoteScoreCalculator {

    /** 综合评分中价格得分权重 */
    private static final BigDecimal WEIGHT_PRICE = new BigDecimal("0.5");
    /** 综合评分中履约评分权重 */
    private static final BigDecimal WEIGHT_PERFORMANCE = new BigDecimal("0.3");
    /** 综合评分中供货周期得分权重 */
    private static final BigDecimal WEIGHT_CYCLE = new BigDecimal("0.2");
    /** 供应商未提供供货周期时采用的交期中性分（0-100） */
    public static final int NEUTRAL_CYCLE_SCORE = 60;

    private QuoteScoreCalculator() {
    }

    /**
     * 价格得分：有效报价中最低价得 100，最高价得 0；全部同价或报价无效时按边界值处理
     */
    public static BigDecimal priceScore(BigDecimal totalAmount, boolean quoteValid,
                                        BigDecimal minTotalAmount, BigDecimal maxTotalAmount,
                                        boolean hasValidQuote) {
        if (!quoteValid || !hasValidQuote) {
            return BigDecimal.ZERO;
        }
        if (maxTotalAmount.compareTo(minTotalAmount) == 0) {
            return BigDecimal.valueOf(100);
        }
        return maxTotalAmount.subtract(totalAmount)
                .divide(maxTotalAmount.subtract(minTotalAmount), 4, RoundingMode.HALF_UP)
                .multiply(BigDecimal.valueOf(100));
    }

    /**
     * 履约得分：供应商履约评分按 0-5 分折算为 0-100，未评分时取 60
     */
    public static BigDecimal performanceScore(BigDecimal supplierPerformanceScore) {
        return supplierPerformanceScore != null
                ? supplierPerformanceScore.multiply(BigDecimal.valueOf(20))
                : BigDecimal.valueOf(60);
    }

    /**
     * 交期得分：同批报价中交期最短得 100，最长得 0；无法解析交期时取中性分
     */
    public static BigDecimal cycleScore(int cycleDays, int minCycle, int maxCycle) {
        if (cycleDays <= 0) {
            return BigDecimal.valueOf(NEUTRAL_CYCLE_SCORE);
        }
        if (maxCycle == minCycle) {
            return BigDecimal.valueOf(100);
        }
        return BigDecimal.valueOf((double) (maxCycle - cycleDays) / (maxCycle - minCycle) * 100);
    }

    /**
     * 三维加权总分，报价无效时为 0
     */
    public static BigDecimal comprehensiveScore(BigDecimal priceScore, BigDecimal performanceScore,
                                                BigDecimal cycleScore, boolean quoteValid) {
        if (!quoteValid) {
            return BigDecimal.ZERO;
        }
        return priceScore.multiply(WEIGHT_PRICE)
                .add(performanceScore.multiply(WEIGHT_PERFORMANCE))
                .add(cycleScore.multiply(WEIGHT_CYCLE))
                .setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * 解析供货周期为天数（"7天" → 7，"2周" → 14，"1月" → 30），无法解析时返回 -1
     */
    public static int parseCycleDays(String supplyCycle) {
        if (supplyCycle == null || supplyCycle.isBlank()) return -1;
        try {
            String digits = supplyCycle.replaceAll("[^0-9]", "");
            if (digits.isEmpty()) return -1;
            int num = Integer.parseInt(digits);
            if (supplyCycle.contains("周")) return num * 7;
            if (supplyCycle.contains("月")) return num * 30;
            return num;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /**
     * 价格是否有效：非空且大于 0
     */
    public static boolean isValidPrice(BigDecimal price) {
        return price != null && price.signum() > 0;
    }
}
