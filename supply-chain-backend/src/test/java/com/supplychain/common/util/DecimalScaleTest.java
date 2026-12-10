package com.supplychain.common.util;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.RoundingMode;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 「库里单价 × 数量 = 库里金额」要在字节层面成立，两个因子都得先归到列口径再相乘：
 * 单价 8.572149 落库是 8.5721，乘 7 得 60.0047 即 60.00，先乘后舍却会得到 60.01，
 * 这半分钱没有任何一处代码能复现，只在月底对账时露头。
 *
 * @author supply-chain
 * @since 2026-12-09
 */
class DecimalScaleTest {

    @Test
    void subtotalRoundsBothFactorsBeforeMultiplying() {
        assertEquals(new BigDecimal("60.00"),
                DecimalScale.subtotal(new BigDecimal("8.572149"), new BigDecimal("7")));
        assertEquals(new BigDecimal("60.01"), new BigDecimal("8.572149")
                .multiply(new BigDecimal("7")).setScale(2, RoundingMode.HALF_UP));
        assertEquals(new BigDecimal("4.13"),
                DecimalScale.subtotal(new BigDecimal("12.5"), new BigDecimal("0.333")));
    }

    @Test
    void storedColumnsMultiplyBackToTheStoredAmount() {
        assertColumnsAgree("8.5714285714", "7");
        assertColumnsAgree("8.572149", "7");
        assertColumnsAgree("3.99995", "100");
        assertColumnsAgree("0.33333", "3");
        assertColumnsAgree("1250.005", "0.5");
        assertColumnsAgree("12.5", "0.333");
    }

    @Test
    void quantityKeepsTwoDecimalsEvenForWholeNumbers() {
        assertEquals(new BigDecimal("5.00"), DecimalScale.quantity(new BigDecimal("5")));
        assertEquals(new BigDecimal("-5.00"), DecimalScale.quantity(new BigDecimal("-5")));
    }

    @Test
    void ceilingsCarryTheSameDigitsAsTheColumns() {
        assertEquals(12, DecimalScale.MAX_PRICE.precision());
        assertEquals(DecimalScale.PRICE, DecimalScale.MAX_PRICE.scale());
        assertEquals(14, DecimalScale.MAX_AMOUNT.precision());
        assertEquals(DecimalScale.AMOUNT, DecimalScale.MAX_AMOUNT.scale());
    }

    @Test
    void nullStaysNullInsteadOfBecomingZero() {
        assertNull(DecimalScale.price(null));
        assertNull(DecimalScale.amount(null));
        assertNull(DecimalScale.quantity(null));
        assertNull(DecimalScale.subtotal(null, BigDecimal.ONE));
        assertNull(DecimalScale.subtotal(BigDecimal.ONE, null));
    }

    private void assertColumnsAgree(String rawPrice, String rawQuantity) {
        BigDecimal price = new BigDecimal(rawPrice);
        BigDecimal quantity = new BigDecimal(rawQuantity);
        BigDecimal fromColumns = DecimalScale.price(price)
                .multiply(DecimalScale.quantity(quantity))
                .setScale(2, RoundingMode.HALF_UP);

        assertEquals(fromColumns, DecimalScale.subtotal(price, quantity), rawPrice + " × " + rawQuantity);
    }
}
