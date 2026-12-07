package com.supplychain.module.inquiry.mapper;

import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.ParameterMapping;
import org.apache.ibatis.mapping.SqlSource;
import org.apache.ibatis.scripting.xmltags.XMLLanguageDriver;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 响应样本查询的 SQL 文本自检：这一段跑在 MySQL 里，Mockito 摸不到，而口径恰好是最容易被改坏的两处——
 * 把 EXISTS 换成 JOIN 会让一张单的多个同类目明细重复计入样本，漏掉 quote_submit_time IS NOT NULL
 * 会把「还没报价」当成一次极快的响应。断言写死在这些字面量上，改坏了就变红。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
class QuoteResponseSampleSqlTest {

    private static final SqlSource SQL_SOURCE = new XMLLanguageDriver()
            .createSqlSource(new Configuration(), script(), Map.class);

    /** 取注解原文而不是抄一份：抄的那份只会跟着人改，不会跟着 SQL 改 */
    private static String script() {
        try {
            Method method = QuoteMapper.class.getMethod("selectResponseSamples",
                    LocalDateTime.class, Collection.class, Long.class);
            return String.join(" ", method.getAnnotation(Select.class).value());
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException("selectResponseSamples 的入参签名变了，SQL 自检跟不上就是白测", e);
        }
    }

    private static BoundSql boundSql(List<Long> supplierIds) {
        return SQL_SOURCE.getBoundSql(Map.of(
                "since", LocalDateTime.of(2026, 6, 1, 0, 0),
                "supplierIds", supplierIds,
                "categoryId", 7L));
    }

    @Test
    void categoryFilterUsesExistsSoOneResponseStaysOneSample() {
        String sql = flatten(boundSql(List.of(11L, 12L)));
        assertTrue(sql.contains("AND EXISTS (SELECT 1 FROM inquiry_order_item it"), "类目过滤必须是半连接: " + sql);
        assertTrue(sql.contains("JOIN product pr ON pr.id = it.product_id"), "类目要经商品表落到 pr.category_id: " + sql);
        assertFalse(sql.contains("JOIN inquiry_order_item"), "一旦 JOIN 明细表，一次响应就会按明细行数重复计入");
    }

    @Test
    void onlySubmittedQuotesInsideLookbackCountAsSamples() {
        String sql = flatten(boundSql(List.of(11L)));
        assertTrue(sql.contains("q.quote_submit_time IS NOT NULL"), "空提交时间不是响应样本: " + sql);
        assertTrue(sql.contains("io.create_time >= ?"), "回看窗靠询价单创建时间收敛: " + sql);
        assertTrue(sql.contains("q.deleted = 0"), "已删除的报价行不能算样本: " + sql);
        assertTrue(sql.contains("AND pr.category_id = ?"), "类目条件要收在子查询里: " + sql);
    }

    @Test
    void foreachBindsExactlyOnePlaceholderPerSupplier() {
        List<String> names = boundSql(List.of(11L, 12L, 13L)).getParameterMappings().stream()
                .map(ParameterMapping::getProperty).toList();
        assertEquals(List.of("since", "__frch_supplierId_0", "__frch_supplierId_1", "__frch_supplierId_2", "categoryId"),
                names);
        assertEquals(3, countPlaceholders(flatten(boundSql(List.of(11L)))), "一家供应商只该占三个绑定值");
    }

    private static String flatten(BoundSql boundSql) {
        return boundSql.getSql().replaceAll("\\s+", " ").trim();
    }

    private static int countPlaceholders(String sql) {
        int hit = 0;
        for (int at = sql.indexOf('?'); at >= 0; at = sql.indexOf('?', at + 1)) {
            hit++;
        }
        return hit;
    }
}
