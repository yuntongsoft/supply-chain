package com.supplychain.common.util;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 金额口径的唯一定义处：
 * 单价列一律 decimal(12,4)，
 * 金额列一律 decimal(14,2)，
 * 台账数量列一律 decimal(10,2)。
 * <p>
 * 落库前先按列口径舍入再参与乘算，是为了让「单价 × 数量 = 金额」这条等式在库里的字节层面成立。
 * 直接把未舍入的乘积交给 MySQL，会得到「库里存的单价 × 数量 ≠ 库里存的金额」，
 * 而这类差异只在月底对账时才暴露，且没有任何一处代码能复现它。
 *
 * @author supply-chain
 * @since 2026-12-09
 */
public final class DecimalScale {

    public static final int PRICE = 4;
    public static final int AMOUNT = 2;
    public static final int QUANTITY = 2;

    /** 单价的整数位上限，用于入参拦截而不是等 MySQL 舍位 */
    public static final BigDecimal MAX_PRICE = new BigDecimal("99999999.9999");
    public static final BigDecimal MAX_AMOUNT = new BigDecimal("999999999999.99");

    private static final RoundingMode MODE = RoundingMode.HALF_UP;

    private DecimalScale() {
    }

    public static BigDecimal price(BigDecimal value) {
        return scale(value, PRICE);
    }

    public static BigDecimal amount(BigDecimal value) {
        return scale(value, AMOUNT);
    }

    public static BigDecimal quantity(BigDecimal value) {
        return scale(value, QUANTITY);
    }

    /** 小计由归到列口径的单价与数量相乘再按 2 位舍入，保证金额等于库里那两列的乘积 */
    public static BigDecimal subtotal(BigDecimal unitPrice, BigDecimal quantity) {
        if (unitPrice == null || quantity == null) {
            return null;
        }
        return price(unitPrice).multiply(quantity(quantity)).setScale(AMOUNT, MODE);
    }

    private static BigDecimal scale(BigDecimal value, int scale) {
        return value == null ? null : value.setScale(scale, MODE);
    }
}
