package com.supplychain.common.util;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ValueConverterTest {

    @Test
    void toLongShouldAcceptNumbersAndNumericStrings() {
        assertEquals(12L, ValueConverter.toLong(12));
        assertEquals(12L, ValueConverter.toLong("12"));
        assertNull(ValueConverter.toLong("abc"));
        assertNull(ValueConverter.toLong(null));
    }

    @Test
    void toIntShouldFallbackToZero() {
        assertEquals(7, ValueConverter.toInt(7L));
        assertEquals(7, ValueConverter.toInt("7"));
        assertEquals(0, ValueConverter.toInt("abc"));
        assertEquals(0, ValueConverter.toInt(null));
    }

    @Test
    void toDecimalShouldAcceptCommonNumericTypes() {
        assertEquals(0, new BigDecimal("12.5").compareTo(ValueConverter.toDecimal("12.5")));
        assertEquals(0, new BigDecimal("12").compareTo(ValueConverter.toDecimal(12)));
        BigDecimal decimal = new BigDecimal("0.75");
        assertEquals(decimal, ValueConverter.toDecimal(decimal));
        assertNull(ValueConverter.toDecimal("abc"));
        assertNull(ValueConverter.toDecimal(null));
    }

    @Test
    void toLocalDateTimeShouldAcceptTimestampAndText() {
        LocalDateTime source = LocalDateTime.of(2026, 11, 5, 10, 30);
        assertEquals(source, ValueConverter.toLocalDateTime(Timestamp.valueOf(source)));
        assertEquals(source, ValueConverter.toLocalDateTime("2026-11-05 10:30:00"));
        assertNull(ValueConverter.toLocalDateTime("not-a-time"));
        assertNull(ValueConverter.toLocalDateTime(null));
    }
}
