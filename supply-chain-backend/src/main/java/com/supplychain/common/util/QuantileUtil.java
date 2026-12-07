package com.supplychain.common.util;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/**
 * 最近秩百分位：P90 只留这一个实现，避免一处取均值一处取百分位，让两个算法对同一批数据给出不同结论。
 * 秩用整数求 ceil(0.9n)，不能写成 Math.ceil(0.9 * n)——double 下 0.9*10 是 9.000000000000002，
 * 会多取一位，n=10 时取到的就是最大样本而不是第 9 位。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
public final class QuantileUtil {

    /** 样本下限：低于 3 条时百分位没有意义，调用方按「取不到」处理并标注原因 */
    public static final int MIN_SAMPLES = 3;

    private QuantileUtil() {
    }

    /**
     * P90，升序后取第 ceil(0.9n) 位的实际样本值（不插值）。
     * 脏值过滤在调用侧做，因为各口径的单位不同（天/分钟），这里只管秩。
     *
     * @return 样本不足 {@link #MIN_SAMPLES} 条时返回 null
     */
    public static Long p90(Collection<Long> samples) {
        if (samples == null || samples.size() < MIN_SAMPLES) {
            return null;
        }
        List<Long> sorted = new ArrayList<>(samples);
        Collections.sort(sorted);
        return sorted.get(rank(sorted.size()));
    }

    /** 第 ceil(0.9n) 位（1 基）换算成下标 */
    private static int rank(int size) {
        return (9 * size + 9) / 10 - 1;
    }
}
