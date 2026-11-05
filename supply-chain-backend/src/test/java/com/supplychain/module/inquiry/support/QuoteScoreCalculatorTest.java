package com.supplychain.module.inquiry.support;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuoteScoreCalculatorTest {

    @Test
    void priceScoreShouldScaleBetweenLowestAndHighest() {
        BigDecimal min = new BigDecimal("100");
        BigDecimal max = new BigDecimal("200");
        assertEquals(0, new BigDecimal("100").compareTo(
                QuoteScoreCalculator.priceScore(min, true, min, max, true)));
        assertEquals(0, BigDecimal.ZERO.compareTo(
                QuoteScoreCalculator.priceScore(max, true, min, max, true)));
        assertEquals(0, new BigDecimal("50").compareTo(
                QuoteScoreCalculator.priceScore(new BigDecimal("150"), true, min, max, true)));
    }

    @Test
    void priceScoreShouldHandleEqualAndInvalidQuotes() {
        BigDecimal same = new BigDecimal("100");
        assertEquals(0, new BigDecimal("100").compareTo(
                QuoteScoreCalculator.priceScore(same, true, same, same, true)));
        assertEquals(0, BigDecimal.ZERO.compareTo(
                QuoteScoreCalculator.priceScore(same, false, same, same, true)));
        assertEquals(0, BigDecimal.ZERO.compareTo(
                QuoteScoreCalculator.priceScore(same, true, same, same, false)));
    }

    @Test
    void performanceScoreShouldConvertFivePointScale() {
        assertEquals(0, new BigDecimal("90").compareTo(
                QuoteScoreCalculator.performanceScore(new BigDecimal("4.5"))));
        assertEquals(0, new BigDecimal("60").compareTo(
                QuoteScoreCalculator.performanceScore(null)));
    }

    @Test
    void cycleScoreShouldRewardShorterCycle() {
        assertEquals(0, new BigDecimal("100").compareTo(
                QuoteScoreCalculator.cycleScore(7, 7, 14)));
        assertEquals(0, BigDecimal.ZERO.compareTo(
                QuoteScoreCalculator.cycleScore(14, 7, 14)));
        assertEquals(0, new BigDecimal("100").compareTo(
                QuoteScoreCalculator.cycleScore(5, 5, 5)));
        assertEquals(0, BigDecimal.valueOf(QuoteScoreCalculator.NEUTRAL_CYCLE_SCORE).compareTo(
                QuoteScoreCalculator.cycleScore(-1, 7, 14)));
    }

    @Test
    void comprehensiveScoreShouldApplyWeights() {
        BigDecimal score = QuoteScoreCalculator.comprehensiveScore(
                new BigDecimal("100"), new BigDecimal("60"), new BigDecimal("100"), true);
        assertEquals(0, new BigDecimal("88.00").compareTo(score));
        assertEquals(0, BigDecimal.ZERO.compareTo(QuoteScoreCalculator.comprehensiveScore(
                new BigDecimal("100"), new BigDecimal("60"), new BigDecimal("100"), false)));
    }

    @Test
    void parseCycleDaysShouldNormalizeUnits() {
        assertEquals(7, QuoteScoreCalculator.parseCycleDays("7天"));
        assertEquals(14, QuoteScoreCalculator.parseCycleDays("2周"));
        assertEquals(30, QuoteScoreCalculator.parseCycleDays("1月"));
        assertEquals(7, QuoteScoreCalculator.parseCycleDays("7"));
        assertEquals(-1, QuoteScoreCalculator.parseCycleDays("abc"));
        assertEquals(-1, QuoteScoreCalculator.parseCycleDays(null));
        assertEquals(-1, QuoteScoreCalculator.parseCycleDays(" "));
    }

    @Test
    void isValidPriceShouldRequirePositiveValue() {
        assertTrue(QuoteScoreCalculator.isValidPrice(BigDecimal.ONE));
        assertFalse(QuoteScoreCalculator.isValidPrice(BigDecimal.ZERO));
        assertFalse(QuoteScoreCalculator.isValidPrice(new BigDecimal("-1")));
        assertFalse(QuoteScoreCalculator.isValidPrice(null));
    }
}
