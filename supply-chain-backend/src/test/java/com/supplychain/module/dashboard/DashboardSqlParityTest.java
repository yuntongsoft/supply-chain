package com.supplychain.module.dashboard;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.purchase.entity.ReplenishmentSuggestion;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 首页看板的 SQL 口径门禁。
 * 卡片走的是各自模块的统计服务与这张 XML 里的状态字面量，下钻链接走的是 StatusEnum，
 * 三者只要有一处改写就会出现「卡片有数、点进去是空列表」，而这种错在界面上看着完全正常。
 * 这里把 XML 里的每个状态字面量按分支钉回枚举，改枚举值或用错枚举时测试先红。
 *
 * @author supply-chain
 * @since 2026-12-09
 */
class DashboardSqlParityTest {

    private static final String NAMESPACE = "com.supplychain.module.dashboard.mapper.DashboardMapper";

    /** 待办清单的十类单据，与 DashboardServiceImpl.PENDING_ACTIONS 的键一一对应 */
    private static final List<String> PENDING_DOC_TYPES = List.of(
            "purchase_request", "inquiry_order", "purchase_order_audit", "purchase_order_picking",
            "purchase_order_abnormal", "wms_inbound", "wms_outbound", "wms_stocktake", "wms_transfer",
            "replenishment");

    /** 仓储与补货积压计数里的五类，必须同时是待办清单里的五类 */
    private static final List<String> BACKLOG_DOC_TYPES = List.of(
            "wms_inbound", "wms_outbound", "wms_stocktake", "wms_transfer", "replenishment");

    private static final Pattern DOC_TYPE_BRANCH =
            Pattern.compile("SELECT\\s+'([a-z_]+)'\\s+AS\\s+doc_?type\\b", Pattern.CASE_INSENSITIVE);

    private static Configuration mapperConfiguration;

    @BeforeAll
    static void loadMapperXml() {
        mapperConfiguration = new MybatisConfiguration();
        String resource = "mapper/DashboardMapper.xml";
        try (InputStream in = DashboardSqlParityTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertTrue(in != null, "找不到 " + resource + "，看板状态口径就无法自检");
            new XMLMapperBuilder(in, mapperConfiguration, resource, mapperConfiguration.getSqlFragments()).parse();
        } catch (Exception e) {
            throw new IllegalStateException("解析 " + resource + " 失败", e);
        }
    }

    /**
     * 积压计数的五个分支逐个对枚举：写错一档会把别的阶段算成待办，界面却只会显示一个偏大的数
     */
    @Test
    void backlogCountsMustUseTheSameStatusTheCardsRouteTo() {
        Map<String, String> branches = branches("countWarehouseBacklog", Map.of());

        assertEquals(BACKLOG_DOC_TYPES.stream().sorted().toList(),
                branches.keySet().stream().sorted().toList(), "积压计数的单据种类与卡片不一致");
        assertStatus(branches, "wms_inbound", StatusEnum.WmsInboundStatus.PENDING_RECEIPT.getValue());
        assertStatus(branches, "wms_outbound", StatusEnum.WmsOutboundStatus.PENDING_AUDIT.getValue());
        assertStatus(branches, "wms_stocktake", StatusEnum.WmsStocktakeStatus.PENDING_AUDIT.getValue());
        assertStatus(branches, "wms_transfer", StatusEnum.WmsTransferStatus.PENDING_RECEIPT.getValue());
        assertTrue(branches.get("replenishment").contains("status = " + ReplenishmentSuggestion.STATUS_PENDING),
                "补货建议计数没有按待处理档位: " + branches.get("replenishment"));
    }

    /**
     * 待办清单的十分支：种类要盖住 PENDING_ACTIONS，状态要与积压计数同一档，
     * 否则同一张单子会在卡片上计一次、在清单里换成另一个阶段
     */
    @Test
    void pendingRowsMustCoverEveryDocTypeAndShareTheBacklogStatuses() {
        Map<String, String> branches = branches("listPendingRows", Map.of("limit", 2));

        assertEquals(PENDING_DOC_TYPES.stream().sorted().toList(),
                branches.keySet().stream().sorted().toList(), "待办清单的单据种类与看板约定不一致");
        assertStatus(branches, "purchase_request", StatusEnum.AuditStatus.PENDING_AUDIT.getValue());
        assertStatus(branches, "inquiry_order", StatusEnum.InquiryStatus.PENDING_QUOTE.getValue());
        assertStatus(branches, "purchase_order_audit", StatusEnum.PurchaseOrderStatus.PENDING_AUDIT.getValue());
        assertInStatuses(branches, "purchase_order_picking", List.of(
                StatusEnum.PurchaseOrderStatus.PENDING_DELIVERY.getValue(),
                StatusEnum.PurchaseOrderStatus.PICKING.getValue()));
        assertInStatuses(branches, "purchase_order_abnormal", List.of(
                StatusEnum.PurchaseOrderStatus.ABNORMAL.getValue(),
                StatusEnum.PurchaseOrderStatus.PARTIALLY_ABNORMAL.getValue()));
        for (String docType : BACKLOG_DOC_TYPES) {
            assertTrue(branches.get(docType).contains(quotedStatusOf(docType)),
                    docType + " 的待办分支与积压计数不是同一档: " + branches.get(docType));
        }
    }

    /**
     * 每类只取最早的几条，靠的是分支内各自的 ORDER BY + LIMIT；
     * 漏掉 LIMIT 的分支会把整表塞进派生表，外层没有排序可救
     */
    @Test
    void everyPendingBranchMustBeCappedOnItsOwn() {
        Map<String, String> branches = branches("listPendingRows", Map.of("limit", 2));

        branches.forEach((docType, sql) -> {
            assertTrue(sql.contains("ORDER BY"), docType + " 的分支没有排序: " + sql);
            assertTrue(sql.contains("LIMIT ?"), docType + " 的分支没有截断: " + sql);
            assertTrue(sql.contains("deleted = 0"), docType + " 的分支漏了逻辑删除: " + sql);
        });
    }

    /**
     * 询价每类只有两个名额，而 MySQL 的 ASC 把 NULL 排在最前：
     * 不带 IS NULL 就是让「未设截止日」的询价占满名额，真正快过期的那条上不了首页
     */
    @Test
    void inquiryBranchRanksUndatedRowsAfterTheOnesWithADeadline() {
        String sql = branches("listPendingRows", Map.of("limit", 2)).get("inquiry_order");

        assertNotNull(sql);
        assertTrue(sql.contains("ORDER BY io.deadline IS NULL, io.deadline ASC"),
                "询价分支没有把未设截止日的行排到最后: " + sql);
    }

    /**
     * 待审核/已驳回/已作废没进履约，算成采购会让趋势线凭空高出一截；
     * 排除集合必须逐项等于 INACTIVE_VALUES，不能写成「小于某值」
     */
    @Test
    void trendMustExcludeExactlyTheInactivePurchaseOrderStatuses() {
        String sql = flatten(boundSql("getTrendData", trendParams(false, false)));
        StringBuilder expected = new StringBuilder("status NOT IN (");
        List<String> inactive = StatusEnum.PurchaseOrderStatus.INACTIVE_VALUES;
        for (int i = 0; i < inactive.size(); i++) {
            expected.append(i > 0 ? ", " : "").append('\'').append(inactive.get(i)).append('\'');
        }
        expected.append(')');
        assertTrue(sql.contains(expected), "趋势的排除集合与 INACTIVE_VALUES 不一致: " + sql);
        assertFalse(sql.contains("status <"), "趋势用了范围比较，新增状态会静默漏算: " + sql);
    }

    /**
     * 分桶表达式决定横轴刻度：跨自然年的按日区间若还用 %m-%d，两个 12-05 会并进一格，
     * 排序也会把 12 月排到 1 月后面
     */
    @Test
    void trendBucketsFollowTheGranularityTheServicePicks() {
        assertTrue(flatten(boundSql("getTrendData", trendParams(true, false)))
                .contains("DATE_FORMAT(COALESCE(audit_time, create_time), '%Y-%m')"), "按月分桶没有用年-月格式");
        assertTrue(flatten(boundSql("getTrendData", trendParams(false, true)))
                .contains("DATE_FORMAT(COALESCE(audit_time, create_time), '%Y-%m-%d')"), "跨年按日分桶没有带年份");
        assertTrue(flatten(boundSql("getTrendData", trendParams(false, false)))
                .contains("DATE_FORMAT(COALESCE(audit_time, create_time), '%m-%d')"), "同一年内的按日分桶格式变了");
    }

    /** 趋势窗口按承诺归期进窗，与报表「进入履约」同一时刻 */
    @Test
    void trendWindowUsesCommitmentTime() {
        assertTrue(flatten(boundSql("getTrendData", trendParams(false, false)))
                .contains("COALESCE(audit_time, create_time) BETWEEN ? AND ?"), "趋势窗口没有按承诺归期过滤");
    }

    /** 要货待审核的数量由 Service 传枚举值，写死在 XML 里就成了第二个真相 */
    @Test
    void pendingRequestCountMustTakeTheStatusFromJava() {
        String sql = flatten(boundSql("countPendingRequests", Map.of("status", "0")));

        assertTrue(sql.contains("status = ?"), "待审核要货单数量把状态写死在 SQL 里了: " + sql);
        assertTrue(sql.contains("deleted = 0"), "待审核要货单数量漏了逻辑删除: " + sql);
    }

    /** 库存金额逐行「数量 × 移动加权成本」再取整，与成本报表同一算法，先乘后转会少一层舍入差 */
    @Test
    void inventoryAmountRoundsEachLineBeforeSumming() {
        String sql = flatten(boundSql("sumInventoryAmount", Map.of()));

        assertTrue(sql.contains("ROUND(quantity * unit_cost, 2)"), "库存金额没有逐行取整: " + sql);
        assertTrue(sql.contains("FROM wms_inventory"), "库存金额取数的表变了: " + sql);
    }

    private static Map<String, Object> trendParams(boolean byMonth, boolean withYear) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("start", LocalDateTime.now().minusDays(7));
        params.put("end", LocalDateTime.now());
        params.put("byMonth", byMonth);
        params.put("withYear", withYear);
        return params;
    }

    /**
     * 按 docType 把 UNION 的分支切开：分支名之后的文本直到下一个分支名，才算这一段条件
     */
    private static Map<String, String> branches(String statement, Map<String, Object> params) {
        String sql = flatten(boundSql(statement, params));
        Matcher matcher = DOC_TYPE_BRANCH.matcher(sql);
        Map<String, String> branches = new LinkedHashMap<>();
        List<int[]> marks = new ArrayList<>();
        List<String> keys = new ArrayList<>();
        while (matcher.find()) {
            keys.add(matcher.group(1));
            marks.add(new int[]{matcher.start(), matcher.end()});
        }
        assertEquals(keys.size(), keys.stream().distinct().count(), statement + " 里出现了重名的单据分支");
        for (int i = 0; i < keys.size(); i++) {
            int from = marks.get(i)[1];
            int to = i + 1 < keys.size() ? marks.get(i + 1)[0] : sql.length();
            branches.put(keys.get(i), sql.substring(from, to));
        }
        assertFalse(branches.isEmpty(), statement + " 没有解析出任何单据分支");
        return branches;
    }

    private static void assertStatus(Map<String, String> branches, String docType, String status) {
        String sql = branches.get(docType);
        assertNotNull(sql, "缺少 " + docType + " 分支");
        assertTrue(sql.contains("status = '" + status + "'"), docType + " 的状态字面量不是 " + status + ": " + sql);
    }

    private static void assertInStatuses(Map<String, String> branches, String docType, List<String> statuses) {
        String sql = branches.get(docType);
        assertNotNull(sql, "缺少 " + docType + " 分支");
        StringBuilder expected = new StringBuilder("status IN (");
        for (int i = 0; i < statuses.size(); i++) {
            expected.append(i > 0 ? ", " : "").append('\'').append(statuses.get(i)).append('\'');
        }
        expected.append(')');
        assertTrue(sql.contains(expected), docType + " 的状态集合不是 " + statuses + ": " + sql);
    }

    /** 待办分支要与积压计数同档，直接复用枚举拼出那段字面量 */
    private static String quotedStatusOf(String docType) {
        return switch (docType) {
            case "wms_inbound" -> "status = '" + StatusEnum.WmsInboundStatus.PENDING_RECEIPT.getValue() + "'";
            case "wms_outbound" -> "status = '" + StatusEnum.WmsOutboundStatus.PENDING_AUDIT.getValue() + "'";
            case "wms_stocktake" -> "status = '" + StatusEnum.WmsStocktakeStatus.PENDING_AUDIT.getValue() + "'";
            case "wms_transfer" -> "status = '" + StatusEnum.WmsTransferStatus.PENDING_RECEIPT.getValue() + "'";
            default -> "status = " + ReplenishmentSuggestion.STATUS_PENDING;
        };
    }

    private static BoundSql boundSql(String statement, Map<String, Object> params) {
        return mapperConfiguration.getMappedStatement(NAMESPACE + "." + statement).getBoundSql(params);
    }

    private static String flatten(BoundSql boundSql) {
        return boundSql.getSql().replaceAll("\\s+", " ");
    }
}
