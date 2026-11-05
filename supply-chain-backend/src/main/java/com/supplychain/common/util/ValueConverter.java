package com.supplychain.common.util;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * Mapper 结果值转换工具，兼容数据库返回的数值、字符串与时间类型
 *
 * @author supply-chain
 * @since 2026-11-05
 */
public final class ValueConverter {

    private ValueConverter() {
    }

    /**
     * 转为 Long，空值或无法解析时返回 null
     */
    public static Long toLong(Object value) {
        if (value == null) return null;
        if (value instanceof Number) return ((Number) value).longValue();
        try {
            return Long.valueOf(value.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 转为 int，空值或无法解析时返回 0
     */
    public static int toInt(Object value) {
        Long num = toLong(value);
        return num != null ? num.intValue() : 0;
    }

    /**
     * 转为 BigDecimal，空值或无法解析时返回 null
     */
    public static BigDecimal toDecimal(Object value) {
        if (value == null) return null;
        if (value instanceof BigDecimal) return (BigDecimal) value;
        if (value instanceof Number) return BigDecimal.valueOf(((Number) value).doubleValue());
        try {
            return new BigDecimal(value.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 转为 LocalDateTime，支持 Timestamp、Date 与日期字符串
     */
    public static LocalDateTime toLocalDateTime(Object value) {
        if (value == null) return null;
        if (value instanceof LocalDateTime) return (LocalDateTime) value;
        if (value instanceof java.sql.Timestamp) return ((java.sql.Timestamp) value).toLocalDateTime();
        if (value instanceof java.util.Date) return ((java.util.Date) value).toInstant()
                .atZone(ZoneId.systemDefault()).toLocalDateTime();
        try {
            return LocalDateTime.parse(value.toString().replace(' ', 'T'));
        } catch (Exception e) {
            return null;
        }
    }
}
