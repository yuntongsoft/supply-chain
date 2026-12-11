package com.supplychain.module.finance;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.finance.dto.StatementOrderLineDTO;
import com.supplychain.module.finance.dto.SupplierPayableDTO;
import com.supplychain.module.finance.mapper.LedgerEntryMapper;
import com.supplychain.module.finance.support.LedgerSupport;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 台账 SQL 口径门禁。
 * 应付页的四个数、对账单的三单差额、账龄桶全部来自这段 CASE WHEN：分录类型写错一位，
 * 界面不会报错，只会给出一张自相平衡却与业务无关的表。这里把 XML 里的每个状态字面量
 * 按投影钉回 StatusEnum，改枚举值或在 SQL 里手写一套口径时测试先红。
 *
 * @author supply-chain
 * @since 2026-12-10
 */
class LedgerSqlParityTest {

    private static final String NAMESPACE = "com.supplychain.module.finance.mapper.LedgerEntryMapper";

    /** 「还有余额」只有一档：XML 的 HAVING 阈值必须与 Java 侧引用同一个常量 */
    private static final String THRESHOLD = LedgerSupport.OPEN_UNIT.toPlainString();

    private static final Pattern ALIAS = Pattern.compile("\\bAS\\s+(\\w+)");

    private static final Pattern STATEMENT_ID =
            Pattern.compile("(?i)<(select|insert|update|delete)\\s+id=\"(\\w+)\"");

    private static Configuration mapperConfiguration;

    /** XML 原文：绑定的 namespace 会把 BaseMapper 的 CRUD 语句一起注进配置，只有原文才看得出这张 XML 自己声明了什么 */
    private static String mapperXml;

    @BeforeAll
    static void loadMapperXml() {
        mapperConfiguration = new MybatisConfiguration();
        String resource = "mapper/LedgerEntryMapper.xml";
        try (InputStream in = LedgerSqlParityTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertTrue(in != null, "找不到 " + resource + "，台账口径就无法自检");
            mapperXml = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            new XMLMapperBuilder(new ByteArrayInputStream(mapperXml.getBytes(StandardCharsets.UTF_8)),
                    mapperConfiguration, resource, mapperConfiguration.getSqlFragments()).parse();
        } catch (Exception e) {
            throw new IllegalStateException("解析 " + resource + " 失败", e);
        }
    }

    /**
     * 接口方法与 statement id 必须一一对应：改了方法名而 XML 没跟着改，
     * MyBatis 在启动期不报错，只在第一次查询时抛「绑定不存在」；XML 里多出来的语句则是没人调的第二个口径
     */
    @Test
    void everyCustomMethodHasItsStatementAndResultType() {
        List<String> declared = Arrays.stream(LedgerEntryMapper.class.getDeclaredMethods())
                .map(Method::getName).sorted().toList();
        List<String> declaredInXml = STATEMENT_ID.matcher(mapperXml).results()
                .map(m -> m.group(2)).sorted().toList();

        assertEquals(declared, declaredInXml, "XML 里的 statement 与 Mapper 方法不一致");
        for (String name : declared) {
            assertTrue(mapperConfiguration.hasStatement(NAMESPACE + "." + name), name + " 没绑到本 Mapper 的命名空间");
        }
        assertEquals(SupplierPayableDTO.class, resultType("selectSupplierPayable"));
        assertEquals(SupplierPayableDTO.class, resultType("selectSupplierTotals"));
        assertEquals(StatementOrderLineDTO.class, resultType("selectStatementLines"));
    }

    /**
     * 别名拼错不会报错，只会让那个数永远是 null 或 0，界面显示的正是「还没有发生」
     */
    @Test
    void everyAliasResolvesToADtoProperty() {
        assertAliases("selectSupplierPayable", payableParams(true), SupplierPayableDTO.class);
        assertAliases("selectSupplierTotals", rangeParams(), SupplierPayableDTO.class);
        assertAliases("selectStatementLines", rangeParams(), StatementOrderLineDTO.class);
    }

    /**
     * 十个分录类型必须被三条投影不重不漏地分完：新增类型没进任何一条 CASE 时，
     * 它会从所有合计里消失，而台账列表仍能看到那一行流水
     */
    @Test
    void everyEntryTypeBelongsToExactlyOneProjection() {
        Set<String> all = Arrays.stream(StatusEnum.LedgerEntryType.values())
                .map(StatusEnum.LedgerEntryType::getValue)
                .collect(Collectors.toCollection(TreeSet::new));
        Set<String> covered = new TreeSet<>();
        covered.addAll(commitmentTypes());
        covered.addAll(payableTypes());
        covered.addAll(settlementTypes());

        assertEquals(all, covered, "有分录类型没有落进任何一条投影");
        assertEquals(all.size(), commitmentTypes().size() + payableTypes().size() + settlementTypes().size(),
                "同一个分录类型出现在两条投影里");
    }

    /**
     * 三条投影各自从枚举推出字面量，再逐字钉回 XML：
     * 下单承诺只有 1 与它的反向行 7，把 7 漏掉就等于作废过的单子还挂在承诺里
     */
    @Test
    void projectionsFollowTheEnumNotTheSql() {
        assertEquals(List.of("1", "7"), commitmentTypes());
        assertEquals(List.of("2", "3", "4", "8", "9"), payableTypes());
        assertEquals(List.of("5", "6", "10"), settlementTypes());

        String fragment = projectionFragment();
        for (String statement : List.of("selectSupplierPayable", "selectSupplierTotals", "selectStatementLines")) {
            String sql = flatten(boundSql(statement, statement.equals("selectSupplierPayable")
                    ? payableParams(true) : rangeParams()));
            assertTrue(sql.contains(fragment), statement + " 的四投影与枚举推导出的口径不一致:\n" + sql);
        }
    }

    /**
     * 未付与未开票是「应付发生额 − 结算额」，不是把承诺也加进来：
     * 承诺进了未付，下了单还没收货的供应商就成了欠款方
     */
    @Test
    void unpaidAndUninvoicedSubtractSettlementFromPayableOnly() {
        String sql = flatten(boundSql("selectSupplierPayable", payableParams(true)));
        String expectedUnpaid = payableSum() + " - " + settlementSum(StatusEnum.LedgerEntryType.PAYMENT)
                + " AS unpaidAmount";
        String expectedUninvoiced = payableSum() + " - " + settlementSum(StatusEnum.LedgerEntryType.INVOICE)
                + " AS uninvoicedAmount";

        assertTrue(sql.contains(expectedUnpaid), "未付款的算式变了:\n" + sql);
        assertTrue(sql.contains(expectedUninvoiced), "未开票的算式变了:\n" + sql);
        // 承诺的字面量集合只该出现在 projectionColumns 里一次，出现在别处就是混进了某个余额算式
        assertEquals(1, occurrences(sql, "le.entry_type IN (" + inList(commitmentTypes()) + ")"),
                "下单承诺被引到了应付余额里:\n" + sql);
    }

    /**
     * 只看还有余额的供应商时，门槛必须与 Java 侧的半分钱一致；
     * 写死成别的数会让列表和顶部卡片在同一行上给出「有余额 / 无余额」两种答案
     */
    @Test
    void unpaidFilterSharesTheJavaRoundingThreshold() {
        String with = flatten(boundSql("selectSupplierPayable", payableParams(true)));
        String without = flatten(boundSql("selectSupplierPayable", payableParams(false)));

        assertTrue(with.contains("HAVING " + payableSum() + " - "
                        + settlementSum(StatusEnum.LedgerEntryType.PAYMENT) + " > " + THRESHOLD),
                "只看待付的 HAVING 与列表口径不同式: " + with);
        assertFalse(without.contains("HAVING"), "未勾选时仍带着余额门槛");
    }

    /**
     * 台账是供应商方向的账，逻辑删除与往来方向一旦漏掉，作废单与别的方向会一起进合计
     */
    @Test
    void everyStatementScopesTheSupplierLedger() {
        for (Map.Entry<String, Map<String, Object>> entry : statements().entrySet()) {
            String sql = flatten(boundSql(entry.getKey(), entry.getValue()));

            assertTrue(sql.contains("FROM ledger_entry le"), entry.getKey() + " 取数的表变了: " + sql);
            assertTrue(sql.contains("LEFT JOIN ledger_entry rt ON rt.id = le.reverse_of AND rt.deleted = 0"),
                    entry.getKey() + " 没有把反向行连回原行: " + sql);
            assertTrue(sql.contains("WHERE le.deleted = 0"), entry.getKey() + " 漏了逻辑删除");
            assertTrue(sql.contains("le.party_type = '" + LedgerSupport.PARTY_SUPPLIER + "'"),
                    entry.getKey() + " 的往来方向不是 supplier");
        }
    }

    /**
     * 台账归期只认业务日期：create_time 是录入日，update_time 会被任何改动刷新，
     * 一旦有语句按它们分桶，期初期末就对不上本期发生额
     */
    @Test
    void periodComesFromBizDateOnly() {
        for (Map.Entry<String, Map<String, Object>> entry : statements().entrySet()) {
            String sql = flatten(boundSql(entry.getKey(), entry.getValue()));

            assertFalse(sql.contains("create_time"), entry.getKey() + " 按录入日归期");
            assertFalse(sql.contains("update_time"), entry.getKey() + " 按更新时间归期");
        }
        String totals = flatten(boundSql("selectSupplierTotals", rangeParams()));
        assertTrue(totals.contains("le.biz_date >= ?") && totals.contains("le.biz_date <= ?"),
                "区间合计没有按业务日期收口: " + totals);

        String lines = flatten(boundSql("selectStatementLines", rangeParams()));
        assertTrue(lines.contains("le.biz_date <= ?"), "对账单明细没有截止日: " + lines);
        assertTrue(lines.contains("MIN(CASE WHEN le.entry_type = '"
                        + StatusEnum.LedgerEntryType.PURCHASE_RECEIVING.getValue()
                        + "' THEN le.due_date END) AS earliestDueDate"),
                "最早到期日不是从收货行取的: " + lines);
    }

    /**
     * 下钻链接与分页排序都按未付款倒序，改成别的列会让首页第一行不是最该付的那笔
     */
    @Test
    void payableListStaysOrderedByWhatIsStillOwed() {
        String sql = flatten(boundSql("selectSupplierPayable", payableParams(true)));

        assertTrue(sql.contains("ORDER BY unpaidAmount DESC, supplierId ASC"), "应付列表的排序变了: " + sql);
        assertTrue(sql.contains("GROUP BY le.party_id"), "应付列表没有按供应商聚合: " + sql);
        assertTrue(sql.contains("le.party_id = ?"), "指定供应商没有进 SQL: " + sql);
    }

    // ---------------------------------------------------------------- 口径拼装

    /** 下单承诺：正向 1 与它的作废反向行 7 */
    private static List<String> commitmentTypes() {
        return withReverses(StatusEnum.LedgerEntryType.PURCHASE_ORDER.getValue());
    }

    /** 应付发生：PAYABLE_VALUES 与其反向行；退供的反向行 9 为正，由符号校验保证 */
    private static List<String> payableTypes() {
        Set<String> types = numericSet();
        for (String value : StatusEnum.LedgerEntryType.PAYABLE_VALUES) {
            types.addAll(withReverses(value));
        }
        return List.copyOf(types);
    }

    /** 发票与付款：结算单作废反向行 10 冲的是这两类，靠 reverse_of 归位 */
    private static List<String> settlementTypes() {
        Set<String> types = numericSet();
        types.addAll(StatusEnum.LedgerEntryType.SETTLEMENT_VALUES);
        types.add(StatusEnum.LedgerEntryType.BILL_REVERSE.getValue());
        return List.copyOf(types);
    }

    private static List<String> withReverses(String value) {
        Set<String> types = numericSet();
        types.add(value);
        String reverse = StatusEnum.LedgerEntryType.reverseOf(value);
        if (reverse != null) {
            types.add(reverse);
        }
        return List.copyOf(types);
    }

    /** 编码是字符串，按字典序排会把 10 排在 2 前面，而 XML 里是按业务顺序写的 */
    private static TreeSet<String> numericSet() {
        return new TreeSet<>(Comparator.comparingInt(Integer::parseInt));
    }

    private static String inList(List<String> types) {
        return types.stream().map(type -> "'" + type + "'").collect(Collectors.joining(", "));
    }

    private static String payableSum() {
        return "SUM(CASE WHEN le.entry_type IN (" + inList(payableTypes()) + ") THEN le.amount ELSE 0 END)";
    }

    private static String settlementSum(StatusEnum.LedgerEntryType type) {
        return "SUM(CASE WHEN le.entry_type = '" + type.getValue() + "' OR (le.entry_type = '"
                + StatusEnum.LedgerEntryType.BILL_REVERSE.getValue() + "' AND rt.entry_type = '"
                + type.getValue() + "') THEN le.amount ELSE 0 END)";
    }

    /** <sql id="projectionColumns"> 展开后的四条投影，三条语句共用同一段 */
    private static String projectionFragment() {
        return "SUM(CASE WHEN le.entry_type IN (" + inList(commitmentTypes()) + ") THEN le.amount ELSE 0 END) AS commitAmount, "
                + payableSum() + " AS payableAmount, "
                + settlementSum(StatusEnum.LedgerEntryType.INVOICE) + " AS invoicedAmount, "
                + settlementSum(StatusEnum.LedgerEntryType.PAYMENT) + " AS paidAmount";
    }

    // ---------------------------------------------------------------- 断言工具

    private Map<String, Object> payableParams(boolean onlyUnpaid) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("supplierId", 30L);
        params.put("onlyUnpaid", onlyUnpaid);
        return params;
    }

    private Map<String, Object> rangeParams() {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("supplierId", 30L);
        params.put("startDate", LocalDate.of(2026, 12, 1));
        params.put("endDate", LocalDate.of(2026, 12, 31));
        return params;
    }

    private Map<String, Map<String, Object>> statements() {
        Map<String, Map<String, Object>> statements = new LinkedHashMap<>();
        statements.put("selectSupplierPayable", payableParams(true));
        statements.put("selectSupplierTotals", rangeParams());
        statements.put("selectStatementLines", rangeParams());
        return statements;
    }

    private void assertAliases(String statement, Map<String, Object> params, Class<?> dto) {
        Set<String> properties = Arrays.stream(dto.getDeclaredFields())
                .filter(field -> !field.isSynthetic())
                .map(Field::getName)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        List<String> aliases = new ArrayList<>();
        Matcher matcher = ALIAS.matcher(flatten(boundSql(statement, params)));
        while (matcher.find()) {
            aliases.add(matcher.group(1));
        }
        assertTrue(aliases.size() >= 4, statement + " 没有解析出别名，正则或 XML 变了");
        List<String> violations = aliases.stream().filter(alias -> !properties.contains(alias)).toList();
        assertTrue(violations.isEmpty(), statement + " 的别名落不到 " + dto.getSimpleName() + " 的字段: " + violations);
    }

    private static int occurrences(String text, String needle) {
        return text.split(Pattern.quote(needle), -1).length - 1;
    }

    private Class<?> resultType(String statement) {
        return mapperConfiguration.getMappedStatement(NAMESPACE + "." + statement)
                .getResultMaps().get(0).getType();
    }

    private String boundSql(String statement, Map<String, Object> params) {
        return mapperConfiguration.getMappedStatement(NAMESPACE + "." + statement).getBoundSql(params).getSql();
    }

    private String flatten(String sql) {
        return sql.replaceAll("\\s+", " ");
    }
}
