package com.supplychain.module.report.support;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.supplychain.common.ai.AiCallRequest;
import com.supplychain.common.ai.AiCallResult;
import com.supplychain.common.ai.AiErrorCode;
import com.supplychain.common.ai.AiGateway;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.report.dto.PurchaseStatsDTO;
import com.supplychain.module.report.dto.WeeklyReportDTO;
import com.supplychain.module.report.service.ReportService;
import com.supplychain.module.sales.dto.SaleMarginReportDTO;
import com.supplychain.module.sales.service.SaleMarginService;
import com.supplychain.module.wms.dto.WmsCostReportDTO;
import com.supplychain.module.wms.service.WmsInventoryService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 周报的底线只有一条：送出去的是区间，不是数。金额一旦跟着周区间出网，
 * 「云端模型不上送 S2」就只剩提示词在拦，而提示词是可以被绕的。
 * 其余断言钉的是区间归一化、环比带、快照指标没有上期，以及 AI 不可用时数字照常交付。
 */
@ExtendWith(MockitoExtension.class)
class WeeklyReportSupportTest {

    private static final BigDecimal PURCHASE = new BigDecimal("35400.00");

    private static final BigDecimal PURCHASE_PREV = new BigDecimal("30000.00");

    /** 已经过完的一周，不受运行当天是周几影响 */
    private static final LocalDate ANCHOR = LocalDate.now().minusDays(10);

    @Mock
    private ReportService reportService;

    @Mock
    private SaleMarginService saleMarginService;

    @Mock
    private WmsInventoryService wmsInventoryService;

    @Mock
    private PurchaseOrderMapper purchaseOrderMapper;

    @Mock
    private AiGateway aiGateway;

    @InjectMocks
    private WeeklyReportSupport support;

    /** LambdaQueryWrapper 拼条件要读实体的列缓存，纯 Mockito 用例不会经过 Mapper 初始化 */
    @BeforeAll
    static void installColumnCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, PurchaseOrder.class));
    }

    /** 任一周内的日期都归到自然周，环比基准是紧邻的前七天 */
    @Test
    void anchorIsNormalisedToTheCalendarWeek() {
        stubData();

        WeeklyReportDTO dto = support.weekly(ANCHOR);

        LocalDate monday = ANCHOR.minusDays(ANCHOR.getDayOfWeek().getValue() - 1L);
        assertEquals(monday, dto.getWeekStart());
        assertEquals(monday.plusDays(6), dto.getWeekEnd());
        assertEquals(monday.minusDays(7), dto.getPrevStart());
        assertEquals(monday.minusDays(1), dto.getPrevEnd());
        assertEquals(Boolean.TRUE, dto.getWeekClosed());

        ArgumentCaptor<LocalDate> start = ArgumentCaptor.forClass(LocalDate.class);
        ArgumentCaptor<LocalDate> end = ArgumentCaptor.forClass(LocalDate.class);
        verify(reportService, times(2)).getPurchaseStats(start.capture(), end.capture());
        assertEquals(List.of(monday, monday.minusDays(7)), start.getAllValues());
        assertEquals(List.of(monday.plusDays(6), monday.minusDays(1)), end.getAllValues());
    }

    /** 未来那一周没有数：退到本周而不是给一张空表，没走完的一周要标出来 */
    @Test
    void openWeekIsClampedToTodayAndFlagged() {
        stubData();
        boolean closedWeek = LocalDate.now().getDayOfWeek() == DayOfWeek.SUNDAY;

        WeeklyReportDTO dto = support.weekly(LocalDate.now().plusDays(30));

        assertEquals(LocalDate.now().with(DayOfWeek.MONDAY), dto.getWeekStart());
        assertEquals(LocalDate.now(), dto.getWeekEnd());
        assertEquals(closedWeek, dto.getWeekClosed());
        if (!closedWeek) {
            assertTrue(dto.getNotes().stream().anyMatch(note -> note.contains("所选周尚未结束")),
                    String.valueOf(dto.getNotes()));
        }
    }

    /** 出网载荷只有登记表里的键，具体金额一个都不出去，异常单计数是唯一精确值 */
    @Test
    void payloadSendsBandsInsteadOfAmounts() {
        stubData();
        stubSummary("本周采购处于 1 万-10 万元区间，环比上升。");

        WeeklyReportDTO dto = support.summarize(ANCHOR);

        ArgumentCaptor<AiCallRequest> captor = ArgumentCaptor.forClass(AiCallRequest.class);
        verify(aiGateway).call(captor.capture());
        AiCallRequest request = captor.getValue();
        Map<String, Object> payload = request.getPayload();

        assertEquals(AiTaskType.WEEKLY_SUMMARY, request.getTask());
        assertEquals(AiTaskType.WEEKLY_SUMMARY.getPayloadFields(), payload.keySet());
        for (Object value : payload.values()) {
            String text = String.valueOf(value);
            assertFalse(text.contains("35400"), "把采购原值送出去了：" + text);
            assertFalse(text.contains("30000"), "把上周采购原值送出去了：" + text);
            assertFalse(text.contains("82000"), "把销售净额原值送出去了：" + text);
            assertFalse(text.contains("456000"), "把库存成本原值送出去了：" + text);
            assertFalse(text.contains("90000"), "把出库成本原值送出去了：" + text);
        }
        assertEquals("1 万-10 万元", payload.get("purchaseAmountBand"));
        assertEquals("上升", payload.get("purchaseTrend"));
        assertEquals("1 万-10 万元", payload.get("salesAmountBand"));
        assertEquals("20-30%", payload.get("grossMarginBand"));
        assertEquals("10 万-50 万元", payload.get("inventoryAmountBand"));
        assertEquals("4-8 周", payload.get("inventoryCoverBand"));
        assertEquals(0, new BigDecimal("1").compareTo((BigDecimal) payload.get("abnormalCount")));
        assertTrue(request.getTextPhrases().containsAll(List.of("已导出", "已补货")));
        assertEquals("READY", dto.getAiReason());
        assertEquals(77L, dto.getAiTaskId().longValue());
    }

    /** 环比相对变化不足 5% 记持平；上期为 0 时百分比没有意义，只给方向 */
    @Test
    void smallSwingsAreFlatAndZeroBaseHasNoPercentage() {
        stubMarginsAndStock();
        stubPurchase(new BigDecimal("100000"), new BigDecimal("98000"));
        when(purchaseOrderMapper.selectCount(any())).thenReturn(0L, 0L);

        WeeklyReportDTO.Metric flat = metric(support.weekly(ANCHOR), "purchaseAmount");
        assertEquals("FLAT", flat.getDirection());
        assertTrue(flat.getDeltaPercent().abs().compareTo(new BigDecimal("5")) < 0);

        stubPurchase(new BigDecimal("100000"), BigDecimal.ZERO);
        WeeklyReportDTO.Metric fromZero = metric(support.weekly(ANCHOR), "purchaseAmount");
        assertNull(fromZero.getDeltaPercent());
        assertEquals("UP", fromZero.getDirection());
    }

    /** 毛利率本身就是百分比：它的上期差是「几个百分点」，与这一列的相对变化不是一种读法，所以不给环比 */
    @Test
    void rateMetricHasNoPercentageOfPercentage() {
        stubData();

        WeeklyReportDTO.Metric rate = metric(support.weekly(ANCHOR), "grossRate");

        assertEquals("%", rate.getUnit());
        assertEquals(0, new BigDecimal("21.40").compareTo(rate.getPrevious()));
        assertNull(rate.getDeltaPercent());
        assertNull(rate.getDirection());
    }

    /** 库存台账不回溯，快照指标没有上期值，硬凑一个环比会读成「库存涨了」 */
    @Test
    void snapshotMetricsHaveNoPreviousPeriod() {
        stubData();

        WeeklyReportDTO dto = support.weekly(ANCHOR);

        WeeklyReportDTO.Metric stock = metric(dto, "stockAmount");
        assertNull(stock.getPrevious());
        assertNull(stock.getDirection());
        assertEquals(0, new BigDecimal("5.1").compareTo(metric(dto, "inventoryCoverWeeks").getValue()));
        assertTrue(dto.getNotes().stream().anyMatch(note -> note.contains("查询时点的快照")),
                String.valueOf(dto.getNotes()));
    }

    /** AI 关闸只影响摘要那一段：数字、结论句与周报本身都要照常交付 */
    @Test
    void numbersSurviveWithoutTheModel() {
        stubData();
        when(aiGateway.call(any())).thenReturn(AiCallResult
                .fail(AiErrorCode.AI_DISABLED, AiErrorCode.AI_DISABLED.getMessage(), null));

        WeeklyReportDTO dto = support.summarize(ANCHOR);

        assertNull(dto.getSummary());
        assertEquals("AI_DISABLED", dto.getAiReason());
        assertEquals(9, dto.getMetrics().size());
        assertNotNull(dto.getOverview());
        assertTrue(dto.getOverview().contains("12 单"), dto.getOverview());
        assertTrue(dto.getOverview().contains("3.54 万元"), dto.getOverview());
        verify(aiGateway, times(1)).call(any());
    }

    /** 导出文件里是数字与那句结论，模型摘要不进文件：摘要与具体周区间没有可回查的绑定 */
    @Test
    void exportCarriesNumbersOnly() {
        stubData();
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();

        support.export(ANCHOR, buffer);

        assertTrue(buffer.size() > 0);
        verify(aiGateway, never()).call(any());
    }

    /** 异常单数与采购报表异常率分子同一谓词：按承诺归期进窗 */
    @Test
    void abnormalOrdersFollowCommitmentEventLikePurchaseReport() {
        stubData();

        support.weekly(ANCHOR);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Wrapper<PurchaseOrder>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(purchaseOrderMapper, times(2)).selectCount(captor.capture());
        assertTrue(captor.getAllValues().stream()
                .allMatch(wrapper -> wrapper.getSqlSegment().contains("COALESCE(audit_time, create_time)")));
    }

    private void stubData() {
        stubPurchase(PURCHASE, PURCHASE_PREV);
        stubMarginsAndStock();
        when(purchaseOrderMapper.selectCount(any())).thenReturn(1L, 3L);
    }

    private void stubPurchase(BigDecimal current, BigDecimal previous) {
        when(reportService.getPurchaseStats(any(), any()))
                .thenReturn(purchase(current, 12L), purchase(previous, 10L));
    }

    private void stubMarginsAndStock() {
        when(saleMarginService.report(any()))
                .thenReturn(margin("82000", "17460", "21.30"), margin("70000", "15000", "21.40"));
        when(wmsInventoryService.costReport(any())).thenReturn(cost("456000", "90000"));
    }

    private void stubSummary(String text) {
        when(aiGateway.call(any())).thenReturn(AiCallResult.builder()
                .success(true)
                .aiTaskId(77L)
                .text(text)
                .model("本地模型")
                .build());
    }

    private WeeklyReportDTO.Metric metric(WeeklyReportDTO dto, String key) {
        return dto.getMetrics().stream().filter(item -> key.equals(item.getKey())).findFirst().orElseThrow();
    }

    private PurchaseStatsDTO purchase(BigDecimal amount, Long orders) {
        return PurchaseStatsDTO.builder()
                .stats(PurchaseStatsDTO.Stats.builder()
                        .totalAmount(amount)
                        .totalOrderCount(orders)
                        .categoryCount(5L)
                        .abnormalRate(0.0)
                        .build())
                .build();
    }

    private SaleMarginReportDTO margin(String netSales, String gross, String rate) {
        SaleMarginReportDTO dto = new SaleMarginReportDTO();
        dto.setNetSalesAmount(new BigDecimal(netSales));
        dto.setGrossProfit(new BigDecimal(gross));
        dto.setGrossRate(new BigDecimal(rate));
        return dto;
    }

    private WmsCostReportDTO cost(String stock, String outbound) {
        WmsCostReportDTO dto = new WmsCostReportDTO();
        dto.setStockAmount(new BigDecimal(stock));
        dto.setOutboundCost(new BigDecimal(outbound));
        return dto;
    }
}
