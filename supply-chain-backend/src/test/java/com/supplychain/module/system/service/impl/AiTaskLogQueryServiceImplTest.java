package com.supplychain.module.system.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.supplychain.common.ai.AiBizType;
import com.supplychain.common.ai.AiEnd;
import com.supplychain.common.ai.AiSwitchGuard;
import com.supplychain.common.ai.AiTaskLedger;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.system.dto.AiDraftDTO;
import com.supplychain.module.system.dto.AiTaskLogDTO;
import com.supplychain.module.system.dto.AiTaskStatusCountDTO;
import com.supplychain.module.system.entity.AiTaskLog;
import com.supplychain.module.system.entity.SysConfig;
import com.supplychain.module.system.mapper.AiTaskLogMapper;
import com.supplychain.module.system.mapper.SysConfigMapper;
import com.supplychain.module.system.vo.AiTaskLogQueryVO;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.InputStream;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * AI 调用记录页的口径闸门：状态计数与分页必须走同一段筛选、同一组回查连接。
 * 本项目反复出现「计数 12、列表只有 9」，这一段只能靠 SQL 文本自证，Mockito 摸不到 XML。
 *
 * @author supply-chain
 * @since 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
class AiTaskLogQueryServiceImplTest {

    private static final String NAMESPACE = "com.supplychain.module.system.mapper.AiTaskLogMapper";

    private static final String TEXT_LIKE = "io.inquiry_no LIKE CONCAT('%', ?, '%')";

    /** 两段 SQL 都必须出现的条件，逐条列出才不会漏掉后加的那一个 */
    private static final String[] SHARED_CONDITIONS = {
        "l.deleted = 0",
        "AND l.task_type = ?",
        "AND l.end_code = ?",
        "AND l.model_id = ?",
        "AND l.create_time >= ?",
        "AND l.create_time <= ?",
        TEXT_LIKE,
        "po.order_no LIKE CONCAT('%', ?, '%')",
        "pr.request_no LIKE CONCAT('%', ?, '%')"
    };

    private static final String[] BIZ_JOINS = {
        "LEFT JOIN inquiry_order io ON io.id = l.biz_id AND l.biz_type = 'inquiry_order'",
        "LEFT JOIN purchase_order po ON po.id = l.biz_id AND l.biz_type = 'purchase_order'",
        "LEFT JOIN purchase_request pr ON pr.id = l.biz_id AND l.biz_type = 'purchase_request'"
    };

    private static Configuration mapperConfiguration;

    @Mock
    private AiTaskLogMapper aiTaskLogMapper;

    @Mock
    private SysConfigMapper sysConfigMapper;

    private AiTaskLogQueryServiceImpl service;

    @BeforeAll
    static void loadMapperXml() {
        mapperConfiguration = new MybatisConfiguration();
        String resource = "mapper/AiTaskLogMapper.xml";
        try (InputStream in = AiTaskLogQueryServiceImplTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertTrue(in != null, "找不到 " + resource + "，分页与计数的口径就无法自检");
            new XMLMapperBuilder(in, mapperConfiguration, resource, mapperConfiguration.getSqlFragments()).parse();
        } catch (Exception e) {
            throw new IllegalStateException("解析 " + resource + " 失败", e);
        }
    }

    @BeforeEach
    void setUp() {
        service = new AiTaskLogQueryServiceImpl(aiTaskLogMapper, new AiTaskLedger(aiTaskLogMapper),
                new AiSwitchGuard(sysConfigMapper));
    }

    /**
     * 关闸时草稿必须在服务端就屏蔽：只靠前端隐藏入口的话，直连接口照样能拿到 AI 值，
     * 「关闭后其余功能与上线前一致」就不成立了。
     */
    @Test
    void draftLookupMustStaySilentWhenTheGlobalSwitchIsOff() {
        when(sysConfigMapper.selectList(any())).thenReturn(List.of());

        assertNull(service.latestDraft(AiTaskType.BID_EVALUATION, AiBizType.INQUIRY_ORDER, 12L, AiEnd.ADMIN));
        verifyNoInteractions(aiTaskLogMapper);
    }

    /** 环节级收紧与总闸同样管用：采购员把 bid_evaluation 关进 ai_llm_disabled_tasks 后不该再看到上次建议 */
    @Test
    void draftLookupMustStaySilentWhenTheTaskIsTightenedOff() {
        when(sysConfigMapper.selectList(any())).thenReturn(List.of(
                config(AiSwitchGuard.KEY_GLOBAL, AiSwitchGuard.VALUE_ON),
                config("ai_llm_disabled_tasks", "bid_evaluation")));

        assertNull(service.latestDraft(AiTaskType.BID_EVALUATION, AiBizType.INQUIRY_ORDER, 12L, AiEnd.ADMIN));
        verifyNoInteractions(aiTaskLogMapper);
    }

    @Test
    void draftLookupMustReadBackTheLatestGeneratedRow() {
        when(sysConfigMapper.selectList(any()))
                .thenReturn(List.of(config(AiSwitchGuard.KEY_GLOBAL, AiSwitchGuard.VALUE_ON)));
        when(aiTaskLogMapper.selectOne(any())).thenReturn(generated(31L));
        when(aiTaskLogMapper.selectById(31L)).thenReturn(generated(31L));

        AiDraftDTO draft = service.latestDraft(AiTaskType.BID_EVALUATION, AiBizType.INQUIRY_ORDER, 12L,
                AiEnd.ADMIN);

        assertNotNull(draft);
        assertEquals(31L, draft.getLogId().longValue());
        assertEquals("[\"bid_evaluation\", \"inquiry_order\", 12]", draft.getDraftValues());
    }

    private SysConfig config(String key, String value) {
        SysConfig config = new SysConfig();
        config.setConfigKey(key);
        config.setConfigValue(value);
        config.setStatus("0");
        return config;
    }

    private AiTaskLog generated(Long id) {
        AiTaskLog row = new AiTaskLog();
        row.setId(id);
        row.setTaskType(AiTaskType.BID_EVALUATION.getCode());
        row.setBizType(AiBizType.INQUIRY_ORDER);
        row.setBizId(12L);
        row.setStatus(AiTaskLedger.STATUS_GENERATED);
        row.setDraftValues("[\"bid_evaluation\", \"inquiry_order\", 12]");
        return row;
    }

    @Test
    void countMustCarryEveryFilterThePageApplies() {
        BoundSql page = boundSql("selectLogPage", fullQuery());
        BoundSql count = boundSql("countByStatus", fullQuery());
        String pageSql = flatten(page);
        String countSql = flatten(count);

        for (String condition : SHARED_CONDITIONS) {
            assertTrue(pageSql.contains(condition), "分页缺条件：" + condition);
            assertTrue(countSql.contains(condition), "计数缺条件：" + condition);
        }
        // 状态本身只由列表挑选：计数条要覆盖全部状态，点一格时其余数字不能跟着塌成 0
        assertTrue(pageSql.contains("AND l.status = ?"), "分页未按状态过滤");
        assertFalse(countSql.contains("l.status = ?"), "计数被状态过滤了");
    }

    @Test
    void countMustResolveTheSameDocumentTables() {
        String countSql = flatten(boundSql("countByStatus", fullQuery()));
        String pageSql = flatten(boundSql("selectLogPage", fullQuery()));

        for (String join : BIZ_JOINS) {
            assertTrue(pageSql.contains(join), "分页缺回查连接：" + join);
            assertTrue(countSql.contains(join), "计数缺回查连接：" + join);
        }
        // 单据行被逻辑删除后审计行仍要读得出单号，所以整段 SQL 里只允许 ai_task_log 自己带 deleted
        assertEquals(1, countOccurrences(pageSql, "deleted = 0"), "业务表上多挂了 deleted 条件");
        assertEquals(1, countOccurrences(countSql, "deleted = 0"), "业务表上多挂了 deleted 条件");
    }

    /** 新登记业务对象类型时回查连接要跟着改，否则这一类的单号列静默退化成 #id */
    @Test
    void everyBizTypeMustBeJoinedBack() {
        List<String> declared = List.of(
                AiBizType.INQUIRY_ORDER, AiBizType.PURCHASE_ORDER, AiBizType.PURCHASE_REQUEST);
        String sql = flatten(boundSql("countByStatus", new AiTaskLogQueryVO()));

        for (String bizType : declared) {
            assertTrue(sql.contains("l.biz_type = '" + bizType + "'"), "缺该业务对象的回查连接: " + bizType);
        }
        assertEquals(declared.size(), countOccurrences(sql, "l.biz_type = "),
                "回查连接多于 AiBizType 登记的类型");
    }

    @Test
    void numericKeywordMustAlsoMatchBizIdButTextKeywordMustNot() {
        AiTaskLogQueryVO numeric = fullQuery();
        numeric.setKeyword("12001");
        assertTrue(flatten(boundSql("selectLogPage", numeric)).contains("l.biz_id = ?"),
                "数字关键词没有参与 biz_id 匹配");

        // 'XJ2026…' 直接和 bigint 比时 MySQL 会静默转成 0，命中第一张单，看起来像筛选失灵
        AiTaskLogQueryVO text = fullQuery();
        text.setKeyword("XJ20261206001");
        String textSql = flatten(boundSql("selectLogPage", text));
        assertFalse(textSql.contains("l.biz_id = ?"), "非数字关键词被当成 ID 去比对，会误命中第一张单");
        assertTrue(textSql.contains(TEXT_LIKE), "单号条件被整段丢掉了");
    }

    @Test
    void taskLabelMustComeFromTheRegistryNotTheRow() {
        AiTaskLogDTO row = new AiTaskLogDTO();
        row.setTaskType("bid_evaluation");
        when(aiTaskLogMapper.selectLogPage(any(), any())).thenReturn(List.of(row));

        PageResult<AiTaskLogDTO> result = service.page(new PageParam(), new AiTaskLogQueryVO());

        assertEquals("评标建议", result.getRecords().get(0).getTaskLabel());
    }

    @Test
    void retiredTaskCodeMustFallBackToItself() {
        AiTaskLogDTO row = new AiTaskLogDTO();
        row.setTaskType("legacy_assistant");
        when(aiTaskLogMapper.selectLogPage(any(), any())).thenReturn(List.of(row));

        PageResult<AiTaskLogDTO> result = service.page(new PageParam(), new AiTaskLogQueryVO());

        assertEquals("legacy_assistant", result.getRecords().get(0).getTaskLabel());
    }

    @Test
    void statusCountMustBucketRowsAndKeepTotalAcrossBuckets() {
        when(aiTaskLogMapper.countByStatus(any())).thenReturn(List.of(
                statusRow(0, 3L), statusRow(1, 5L), statusRow(2, 11L),
                statusRow(3, 2L), statusRow(4, 1L), statusRow(9, 1L)));

        AiTaskStatusCountDTO counts = service.statusCount(new AiTaskLogQueryVO());

        assertEquals(3, counts.getPending());
        assertEquals(5, counts.getGenerated());
        assertEquals(11, counts.getAdopted());
        assertEquals(2, counts.getIgnored());
        assertEquals(1, counts.getFailed());
        // 状态 9 落不进任何一格，但仍然算进总数：宁可「全部」比五个桶多一行，也不把它抹掉
        assertEquals(23L, counts.getTotal());
    }

    /** 计数与列表吃同一个筛选对象：服务层另拼一份，两条 SQL 的条件就可能各走各的 */
    @Test
    void statusCountMustReceiveTheFilterObjectAsIs() {
        AiTaskLogQueryVO query = fullQuery();

        service.statusCount(query);

        ArgumentCaptor<AiTaskLogQueryVO> captor = ArgumentCaptor.forClass(AiTaskLogQueryVO.class);
        verify(aiTaskLogMapper).countByStatus(captor.capture());
        assertSame(query, captor.getValue(), "服务层重建了筛选对象，计数与列表的条件不再同源");
    }

    /** 账本按保留期只增不删，空区间一旦放过就是三张单据表的 LEFT JOIN 加两个 LIKE 扫全表 */
    @Test
    void missingTimeRangeMustFallBackToTheDefaultWindow() {
        AiTaskLogQueryVO query = new AiTaskLogQueryVO();

        AiTaskStatusCountDTO counts = service.statusCount(query);

        assertEquals(7, ChronoUnit.DAYS.between(query.getStartTime(), query.getEndTime()));
        // 卡片数字统计的是哪一段，页面看不出来就会被读成「半年都没人用」
        assertTrue(counts.getWindowNote() != null && !counts.getWindowNote().isBlank(),
                "取窗被兜底过却没有回话给页面");
    }

    @Test
    void invertedRangeMustFallBackInsteadOfMatchingNothing() {
        AiTaskLogQueryVO query = new AiTaskLogQueryVO();
        query.setStartTime(LocalDateTime.of(2026, 12, 6, 8, 0));
        query.setEndTime(LocalDateTime.of(2026, 12, 6, 8, 0));

        service.statusCount(query);

        assertTrue(query.getStartTime().isBefore(query.getEndTime()), "起止相等时窗口内什么都查不到");
    }

    /** 用户自己选的区间不能被悄悄改写：页面显示的时间与查的时间必须是同一段 */
    @Test
    void explicitValidRangeMustPassThroughUntouched() {
        AiTaskLogQueryVO query = fullQuery();

        AiTaskStatusCountDTO counts = service.statusCount(query);

        assertEquals(LocalDateTime.of(2026, 12, 1, 0, 0), query.getStartTime());
        assertNull(counts.getWindowNote());
    }

    @Test
    void pageAndCountMustApplyTheSameWindowCeiling() {
        when(aiTaskLogMapper.selectLogPage(any(), any())).thenReturn(List.of());
        AiTaskLogQueryVO forPage = overWideRange();
        AiTaskLogQueryVO forCount = overWideRange();

        service.page(new PageParam(), forPage);
        service.statusCount(forCount);

        assertEquals(LocalDateTime.of(2026, 9, 7, 12, 0), forPage.getStartTime(), "跨度上限没收敛");
        assertEquals(forCount.getStartTime(), forPage.getStartTime(), "计数与列表各收敛了一次，不是同一段时间");
    }

    private static AiTaskLogQueryVO fullQuery() {
        AiTaskLogQueryVO query = new AiTaskLogQueryVO();
        query.setTaskType("bid_evaluation");
        query.setStatus(1);
        query.setEndCode("admin");
        query.setModelId(7L);
        query.setKeyword("XJ20261206001");
        query.setStartTime(LocalDateTime.of(2026, 12, 1, 0, 0));
        query.setEndTime(LocalDateTime.of(2026, 12, 6, 23, 59, 59));
        return query;
    }

    private static AiTaskLogQueryVO overWideRange() {
        AiTaskLogQueryVO query = new AiTaskLogQueryVO();
        query.setStartTime(LocalDateTime.of(2020, 1, 1, 0, 0));
        query.setEndTime(LocalDateTime.of(2026, 12, 6, 12, 0));
        return query;
    }

    private static Map<String, Object> statusRow(int status, long total) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("status", status);
        row.put("total", total);
        return row;
    }

    private static BoundSql boundSql(String statement, AiTaskLogQueryVO query) {
        MappedStatement ms = mapperConfiguration.getMappedStatement(NAMESPACE + "." + statement);
        return ms.getBoundSql(Map.of("q", query));
    }

    private static String flatten(BoundSql boundSql) {
        return boundSql.getSql().replaceAll("\\s+", " ");
    }

    private static int countOccurrences(String text, String needle) {
        int hit = 0;
        for (int at = text.indexOf(needle); at >= 0; at = text.indexOf(needle, at + needle.length())) {
            hit++;
        }
        return hit;
    }
}
