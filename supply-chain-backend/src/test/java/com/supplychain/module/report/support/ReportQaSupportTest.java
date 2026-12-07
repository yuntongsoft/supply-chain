package com.supplychain.module.report.support;

import com.supplychain.common.ai.AiCallRequest;
import com.supplychain.common.ai.AiCallResult;
import com.supplychain.common.ai.AiEnd;
import com.supplychain.common.ai.AiErrorCode;
import com.supplychain.common.ai.AiGateway;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.common.ai.AiTrigger;
import com.supplychain.module.report.dto.PurchaseStatsDTO;
import com.supplychain.module.report.dto.ReportQaDTO;
import com.supplychain.module.report.dto.StoreStatsDTO;
import com.supplychain.module.report.dto.SupplierStatsDTO;
import com.supplychain.module.report.service.ReportService;
import com.supplychain.module.report.vo.ReportAskVO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 报表问答的边界都在这里：目录与报表 DTO 是否同字段、模型报出目录外的编码时怎么处理、
 * 区间与行数的收敛、过滤词必须来自提问原文，以及模型没答上来时报表接口一次都不该被调。
 * 答案里的数字全部来自 ReportService，所以断言读的是「传进去的区间」与「格式化后的原值」，
 * 而不是模型说的话。
 */
@ExtendWith(MockitoExtension.class)
class ReportQaSupportTest {

    private static final String QUESTION = "最近采购金额最高的门店";

    /** 与 ReportQaSupport 里请求网关的 outputFields 同一份：模型只能回答这几个键 */
    private static final Set<String> TASK_OUTPUTS = Set.of(
            "dataset", "metrics", "sortMetric", "sortOrder", "topN", "startDate", "endDate", "keyword");

    @Mock
    private ReportService reportService;

    @Mock
    private AiGateway aiGateway;

    @InjectMocks
    private ReportQaSupport support;

    /** 目录里的编码必须是统计 DTO 真实存在的字段，否则「指标与报表一致」只是句口号 */
    @Test
    void everyCatalogMetricCodeIsARealReportField() {
        for (ReportDataset dataset : ReportDataset.values()) {
            Set<String> summaryFields = fieldNames(summaryClass(dataset));
            Set<String> detailFields = fieldNames(detailClass(dataset));
            for (ReportMetric metric : dataset.getSummaryMetrics()) {
                assertTrue(summaryFields.contains(metric.code()),
                        dataset.getCode() + " 的汇总指标 " + metric.code() + " 不在报表 DTO 里");
            }
            for (ReportMetric metric : dataset.getDetailMetrics()) {
                assertTrue(detailFields.contains(metric.code()),
                        dataset.getCode() + " 的明细指标 " + metric.code() + " 不在报表 DTO 里");
            }
            assertTrue(detailFields.contains(dataset.getDefaultSortMetric()),
                    dataset.getCode() + " 的默认排序字段不是明细列");
        }
    }

    /** 上送的只有指标目录与提问，没有任何单据行，也没有表名列名 */
    @Test
    void payloadCarriesOnlyTheMetricCatalog() {
        when(aiGateway.call(any())).thenReturn(fail(AiErrorCode.AI_DISABLED));

        support.ask(ask(QUESTION));

        ArgumentCaptor<AiCallRequest> captor = ArgumentCaptor.forClass(AiCallRequest.class);
        verify(aiGateway).call(captor.capture());
        AiCallRequest request = captor.getValue();
        Map<String, Object> payload = request.getPayload();
        assertEquals(Set.of("question", "today", "datasets"), payload.keySet());
        assertEquals(QUESTION, payload.get("question"));
        assertEquals(LocalDate.now().toString(), payload.get("today"));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> datasets = (List<Map<String, Object>>) payload.get("datasets");
        assertEquals(3, datasets.size());
        Map<String, Object> store = datasets.get(0);
        assertEquals("store", store.get("code"));
        assertEquals("门店多维分析", store.get("name"));
        assertEquals(List.of("activeStoreCount", "totalRequestCount", "totalAmount", "fulfillmentRate"),
                codes(store.get("summary")));
        assertEquals(List.of("requestCount", "amount", "orderCount"), codes(store.get("detail")));
        assertSame(AiTaskType.REPORT_QA, request.getTask());
        assertEquals(AiEnd.ADMIN, request.getEnd());
        assertEquals("report", request.getBizType());
        assertNull(request.getBizId());
        assertEquals(AiTrigger.CLICK.code(), request.getTriggerType());
        assertEquals(TASK_OUTPUTS, request.getOutputFields());
    }

    /** 模型答的是哪几个键由请求里的 outputFields 决定，网关只会把这些键递回来 */
    @Test
    void modelFailureNeverTouchesTheReport() {
        when(aiGateway.call(any())).thenReturn(fail(AiErrorCode.NO_MODEL));

        ReportQaDTO dto = support.ask(ask(QUESTION));

        assertEquals("NO_MODEL", dto.getAiReason());
        assertNull(dto.getDataset());
        assertNull(dto.getAnswer());
        assertTrue(dto.getRows().isEmpty());
        verify(reportService, never()).getStoreStats(any(), any());
        verify(reportService, never()).getPurchaseStats(any(), any());
        verify(reportService, never()).getSupplierStats(any(), any());
    }

    /** 提问没点明时间时按页面当前区间取数，这样屏幕上看到的数与答案是同一个区间 */
    @Test
    void fallsBackToThePageRangeAndAnswersWithReportNumbers() {
        LocalDate pageStart = LocalDate.now().minusDays(20);
        LocalDate pageEnd = LocalDate.now().minusDays(1);
        stub(ok(Map.of(
                "dataset", "store",
                "metrics", List.of("totalAmount", "fulfillmentRate"),
                "sortMetric", "amount")));
        when(reportService.getStoreStats(pageStart, pageEnd)).thenReturn(storeStats());

        ReportQaDTO dto = support.ask(ask(QUESTION, pageStart, pageEnd));

        verify(reportService).getStoreStats(pageStart, pageEnd);
        assertEquals("store", dto.getDataset());
        assertEquals("门店多维分析", dto.getDatasetLabel());
        assertEquals("门店", dto.getDimension());
        assertEquals(pageStart, dto.getStartDate());
        assertEquals(pageEnd, dto.getEndDate());
        assertEquals(List.of("采购金额", "订单履约率"), names(dto.getSummary()));
        assertEquals("35,400.00元", dto.getSummary().get(0).getText());
        assertEquals("86.5%", dto.getSummary().get(1).getText());
        assertEquals("READY", dto.getAiReason());
        assertTrue(dto.getAnswer().contains("35,400.00元"));
        assertTrue(dto.getAnswer().contains("A 店 12,000.00元"));
        assertEquals("降序", dto.getSortOrderLabel());
        assertEquals(List.of("A 店", "B 店"), dto.getRows().stream()
                .map(ReportQaDTO.Row::getLabel).collect(Collectors.toList()));
    }

    /** 目录外的编码不能变成一个 0 挂在答案里，也不能把整句问答变成失败 */
    @Test
    void unknownMetricCodesAreDroppedAndReported() {
        stub(ok(Map.of("dataset", "store", "metrics", List.of("grossProfit", "stockValue"))));
        when(reportService.getStoreStats(any(), any())).thenReturn(storeStats());

        ReportQaDTO dto = support.ask(ask("毛利率和库存金额怎么样"));

        assertTrue(dto.getRows().isEmpty(), "没落到明细编码时不倒明细行");
        assertEquals(List.of("活跃门店数", "要货单量", "采购金额", "订单履约率"), names(dto.getSummary()),
                "一个编码都没落进目录时要退回汇总口径，而不是只回一句不支持");
        assertTrue(dto.getNotes().stream().anyMatch(note -> note.contains("2 个指标不在现有报表口径里")),
                String.valueOf(dto.getNotes()));
        assertFalse(dto.getAnswer().contains("grossProfit"), "目录外的编码不该出现在答案里");
        assertEquals("READY", dto.getAiReason());
    }

    /** 越权面：模型把数据集换成报表之外的对象时不查库，页面拿到的是「可以问哪三张报表」 */
    @Test
    void datasetOutsideTheCatalogQueriesNothing() {
        stub(ok(Map.of("dataset", "inventory", "metrics", List.of("stockValue"))));

        ReportQaDTO dto = support.ask(ask("库存周转天数是多少"));

        assertEquals("OUT_OF_SCOPE", dto.getAiReason());
        assertNull(dto.getDataset());
        assertTrue(dto.getNotes().contains("目前只支持按门店多维分析、采购品类分析、供应商绩效分析这三张报表提问"));
        verify(reportService, never()).getStoreStats(any(), any());
        verify(reportService, never()).getSupplierStats(any(), any());
    }

    /** 只回编码不回数据集时，能唯一对上三张报表中的哪一张就按哪一张问 */
    @Test
    void datasetIsInferredOnlyWhenTheMetricsAreUnambiguous() {
        stub(ok(Map.of("metrics", List.of("abnormalRate"))));
        when(reportService.getPurchaseStats(any(), any())).thenReturn(purchaseStats());

        ReportQaDTO dto = support.ask(ask("异常单率高不高"));

        assertEquals("purchase", dto.getDataset());
        assertEquals(List.of("异常单率"), names(dto.getSummary()));
        // 报表页把 3.0 显示成 "3%"，答案里的写法必须跟屏幕上的同一个数
        assertEquals("3%", dto.getSummary().get(0).getText());
    }

    /** totalAmount 在门店与采购两张报表里都有，编码对不出唯一数据集时判成不支持 */
    @Test
    void ambiguousMetricsAreNotGuessed() {
        stub(ok(Map.of("metrics", List.of("totalAmount"))));

        ReportQaDTO dto = support.ask(ask("采购金额是多少"));

        assertEquals("OUT_OF_SCOPE", dto.getAiReason());
        verify(reportService, never()).getStoreStats(any(), any());
        verify(reportService, never()).getPurchaseStats(any(), any());
    }

    /** 区间与行数都要有上限：模型可以把 endDate 写成明年，也可以要求倒出全表 */
    @Test
    void windowAndRowLimitAreClamped() {
        LocalDate future = LocalDate.now().plusDays(30);
        stub(ok(Map.of(
                "dataset", "store",
                "metrics", List.of("amount"),
                "startDate", "2020-01-01",
                "endDate", future.toString(),
                "topN", 500)));
        when(reportService.getStoreStats(any(), any())).thenReturn(storeStats());

        ReportQaDTO dto = support.ask(ask(QUESTION));

        assertEquals(LocalDate.now(), dto.getEndDate());
        assertEquals(LocalDate.now().minusDays(365), dto.getStartDate());
        assertTrue(dto.getNotes().stream().anyMatch(note -> note.contains("结束日期晚于今天")), String.valueOf(dto.getNotes()));
        assertTrue(dto.getNotes().stream().anyMatch(note -> note.contains("统计跨度超过一年")), String.valueOf(dto.getNotes()));
        assertTrue(dto.getNotes().stream().anyMatch(note -> note.contains("明细行数按 20 行上限收敛")), String.valueOf(dto.getNotes()));
    }

    /** 过滤词只认提问里出现过的原文：模型自己补一个门店名去过滤，答案会像是查过却没有 */
    @Test
    void keywordMustComeFromTheQuestion() {
        stub(ok(Map.of("dataset", "store", "metrics", List.of("amount"), "keyword", "华润万家")));
        when(reportService.getStoreStats(any(), any())).thenReturn(storeStats());

        ReportQaDTO invented = support.ask(ask("哪个门店采购金额最高"));
        assertTrue(invented.getNotes().contains("名称过滤词与提问对不上，已按全部记录统计"));
        assertEquals(List.of("A 店", "B 店"), invented.getRows().stream()
                .map(ReportQaDTO.Row::getLabel).collect(Collectors.toList()));

        stub(ok(Map.of("dataset", "store", "metrics", List.of("amount"), "keyword", "B 店")));
        ReportQaDTO matched = support.ask(ask("B 店的采购金额是多少"));
        assertEquals("B 店", matched.getKeyword());
        assertEquals(List.of("B 店"), matched.getRows().stream()
                .map(ReportQaDTO.Row::getLabel).collect(Collectors.toList()));

        stub(ok(Map.of("dataset", "store", "metrics", List.of("amount"), "keyword", "C 店")));
        ReportQaDTO empty = support.ask(ask("C 店的采购金额是多少"));
        assertTrue(empty.getRows().isEmpty());
        assertTrue(empty.getAnswer().contains("没有找到匹配的记录"));
    }

    /** 问「最低」时排序要反过来，缺数的行不能被当成 0 排到最前面 */
    @Test
    void ascendingSortKeepsMissingValuesLast() {
        stub(ok(Map.of("dataset", "supplier", "metrics", List.of("winRate"), "sortOrder", "asc")));
        when(reportService.getSupplierStats(any(), any())).thenReturn(supplierStats());

        ReportQaDTO dto = support.ask(ask("中标率最低的两家供应商"));

        assertEquals("supplier", dto.getDataset());
        assertEquals("升序", dto.getSortOrderLabel());
        assertEquals(List.of("甲供应商", "丙供应商", "乙供应商"), dto.getRows().stream()
                .map(ReportQaDTO.Row::getLabel).collect(Collectors.toList()));
        assertEquals("—", dto.getRows().get(2).getCells().get(0).getText());
        assertTrue(dto.getAnswer().contains("首行 甲供应商 0%"), dto.getAnswer());
    }

    private void stub(AiCallResult result) {
        when(aiGateway.call(any())).thenReturn(result);
    }

    private ReportAskVO ask(String question) {
        return ask(question, null, null);
    }

    private ReportAskVO ask(String question, LocalDate start, LocalDate end) {
        ReportAskVO vo = new ReportAskVO();
        vo.setQuestion(question);
        vo.setStartDate(start);
        vo.setEndDate(end);
        return vo;
    }

    private AiCallResult fail(AiErrorCode code) {
        return AiCallResult.fail(code, code.getMessage(), null);
    }

    private AiCallResult ok(Map<String, Object> values) {
        return AiCallResult.builder()
                .success(true)
                .aiTaskId(88L)
                .values(values)
                .model("本地模型")
                .rationale("按门店报表取近三十天的采购金额")
                .build();
    }

    private StoreStatsDTO storeStats() {
        return StoreStatsDTO.builder()
                .stats(StoreStatsDTO.Stats.builder()
                        .activeStoreCount(2L)
                        .totalRequestCount(15L)
                        .totalAmount(new BigDecimal("35400"))
                        .fulfillmentRate(86.5)
                        .build())
                .records(List.of(
                        StoreStatsDTO.StoreRecord.builder().name("A 店").requestCount(9L)
                                .amount(new BigDecimal("12000")).orderCount(4).build(),
                        StoreStatsDTO.StoreRecord.builder().name("B 店").requestCount(6L)
                                .amount(new BigDecimal("9000")).orderCount(3).build()))
                .build();
    }

    private PurchaseStatsDTO purchaseStats() {
        return PurchaseStatsDTO.builder()
                .stats(PurchaseStatsDTO.Stats.builder()
                        .totalAmount(new BigDecimal("35400"))
                        .totalOrderCount(12L)
                        .categoryCount(5L)
                        .abnormalRate(3.0)
                        .build())
                .records(List.of(PurchaseStatsDTO.CategoryRecord.builder()
                        .category("生鲜").amount(new BigDecimal("20000")).orderCount(7).supplierCount(3).build()))
                .build();
    }

    private SupplierStatsDTO supplierStats() {
        return SupplierStatsDTO.builder()
                .stats(SupplierStatsDTO.Stats.builder()
                        .activeSupplierCount(6L)
                        .newSupplierCount(1L)
                        .avgScore(4.8)
                        .totalQuotes(30L)
                        .onTimeDeliveryRate(95.0)
                        .build())
                .records(List.of(
                        SupplierStatsDTO.SupplierRecord.builder().name("甲供应商").quoteCount(6L)
                                .winCount(0L).winRate(0).totalAmount(BigDecimal.ZERO).build(),
                        SupplierStatsDTO.SupplierRecord.builder().name("乙供应商").quoteCount(4L)
                                .winCount(0L).winRate(null).totalAmount(BigDecimal.ZERO).build(),
                        SupplierStatsDTO.SupplierRecord.builder().name("丙供应商").quoteCount(8L)
                                .winCount(6L).winRate(75).totalAmount(new BigDecimal("18000")).build()))
                .build();
    }

    private List<String> names(List<ReportQaDTO.Value> values) {
        return values.stream().map(ReportQaDTO.Value::getName).collect(Collectors.toList());
    }

    private List<String> codes(Object node) {
        if (!(node instanceof List<?> list)) {
            return List.of();
        }
        return list.stream()
                .filter(Map.class::isInstance)
                .map(item -> String.valueOf(((Map<?, ?>) item).get("code")))
                .collect(Collectors.toList());
    }

    private Set<String> fieldNames(Class<?> type) {
        Set<String> names = new LinkedHashSet<>();
        for (Field field : type.getDeclaredFields()) {
            names.add(field.getName());
        }
        return names;
    }

    private Class<?> summaryClass(ReportDataset dataset) {
        return switch (dataset) {
            case STORE -> StoreStatsDTO.Stats.class;
            case PURCHASE -> PurchaseStatsDTO.Stats.class;
            case SUPPLIER -> SupplierStatsDTO.Stats.class;
        };
    }

    private Class<?> detailClass(ReportDataset dataset) {
        return switch (dataset) {
            case STORE -> StoreStatsDTO.StoreRecord.class;
            case PURCHASE -> PurchaseStatsDTO.CategoryRecord.class;
            case SUPPLIER -> SupplierStatsDTO.SupplierRecord.class;
        };
    }
}
