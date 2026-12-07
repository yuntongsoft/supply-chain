package com.supplychain.common.util;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 秩必须是整数运算：写成 Math.ceil(0.9 * n) 时 double 下 0.9*10 是 9.000000000000002，
 * n=10 会取到第 10 位（即最大值），样本量刚好凑整十时 P90 被抬成 P100。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
class QuantileUtilTest {

    @Test
    void tenSamplesTakeTheNinthRankNotTheTenth() {
        assertEquals(9L, QuantileUtil.p90(List.of(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L, 10L)).longValue());
    }

    @Test
    void fourSamplesTakeTheFourthRank() {
        assertEquals(240L, QuantileUtil.p90(List.of(30L, 60L, 90L, 240L)).longValue());
    }

    @Test
    void fewerThanThreeSamplesIsNotAPercentileYet() {
        assertNull(QuantileUtil.p90(List.of()));
        assertNull(QuantileUtil.p90(List.of(60L)));
        assertNull(QuantileUtil.p90(List.of(60L, 120L)));
        assertEquals(120L, QuantileUtil.p90(List.of(60L, 120L, 30L)).longValue());
    }
}
