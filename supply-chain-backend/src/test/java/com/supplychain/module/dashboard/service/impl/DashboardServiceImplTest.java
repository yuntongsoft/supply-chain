package com.supplychain.module.dashboard.service.impl;

import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.dashboard.dto.DashboardCategoryItemDTO;
import com.supplychain.module.dashboard.dto.DashboardDTO;
import com.supplychain.module.dashboard.dto.DashboardPendingItemDTO;
import com.supplychain.module.dashboard.dto.DashboardPendingRowDTO;
import com.supplychain.module.dashboard.dto.DashboardStatCardDTO;
import com.supplychain.module.dashboard.mapper.DashboardMapper;
import com.supplychain.module.inquiry.dto.InquiryStatisticsDTO;
import com.supplychain.module.inquiry.service.InquiryOrderService;
import com.supplychain.module.purchase.dto.PurchaseOrderStatisticsDTO;
import com.supplychain.module.purchase.service.PurchaseOrderService;
import com.supplychain.module.report.dto.PurchaseStatsDTO;
import com.supplychain.module.report.service.ReportService;
import com.supplychain.module.sales.dto.SaleMarginReportDTO;
import com.supplychain.module.sales.service.SaleMarginService;
import com.supplychain.module.sales.vo.SaleMarginQueryVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 首页看板取数编排：窗口收敛、分块降级、卡片与下钻链接同口径、待办的分级与排序。
 * 状态字面量与 SQL 的对应关系由 DashboardSqlParityTest 守，这里只盯 Service 这一层能错的东西。
 *
 * @author supply-chain
 * @since 2026-12-09
 */
@ExtendWith(MockitoExtension.class)
class DashboardServiceImplTest {

    private static final LocalDate WINDOW_START = LocalDate.of(2026, 12, 1);
    private static final LocalDate WINDOW_END = LocalDate.of(2026, 12, 3);

    /** 待办清单约定的十类单据，与 SQL 的 UNION 分支同一套键 */
    private static final List<String> PENDING_DOC_TYPES = List.of(
            "purchase_request", "inquiry_order", "purchase_order_audit", "purchase_order_picking",
            "purchase_order_abnormal", "wms_inbound", "wms_outbound", "wms_stocktake", "wms_transfer",
            "replenishment");

    @Mock
    private DashboardMapper dashboardMapper;

    @Mock
    private PurchaseOrderService purchaseOrderService;

    @Mock
    private InquiryOrderService inquiryOrderService;

    @Mock
    private ReportService reportService;

    @Mock
    private SaleMarginService saleMarginService;

    private DashboardServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DashboardServiceImpl(dashboardMapper, purchaseOrderService, inquiryOrderService,
                reportService, saleMarginService);
    }

    /**
     * 不给区间就取「结束日所在月首日 ~ 今天」，并把边界收成整天：
     * 首页第一屏的数字必须能被毛利报表用同一段时间复现
     */
    @Test
    void missingWindowDefaultsToTheCurrentMonthClosedAtBothEnds() {
        DashboardDTO dto = service.getStatistics(null, null);

        LocalDate today = LocalDate.now();
        assertEquals(today.withDayOfMonth(1) + " ~ " + today, dto.getWindowLabel());
        ArgumentCaptor<SaleMarginQueryVO> captor = ArgumentCaptor.forClass(SaleMarginQueryVO.class);
        verify(saleMarginService).report(captor.capture());
        assertEquals(today.withDayOfMonth(1).atStartOfDay(), captor.getValue().getStartTime());
        assertEquals(today.atTime(LocalTime.MAX), captor.getValue().getEndTime());
        verify(dashboardMapper).countPendingRequests(StatusEnum.AuditStatus.PENDING_AUDIT.getValue());
    }

    /**
     * 倒挂的区间调过来、超过上限的从结束日往前截，否则界面拿到的窗口读不出东西，
     * 趋势还会因为起始日晚于结束日而只剩一个刻度
     */
    @Test
    void invertedAndOversizedWindowsAreRepairedBeforeQuerying() {
        DashboardDTO inverted = service.getStatistics(LocalDate.of(2026, 12, 5), LocalDate.of(2026, 11, 20));
        assertEquals("2026-11-20 ~ 2026-12-05", inverted.getWindowLabel());

        DashboardDTO oversized = service.getStatistics(LocalDate.of(2024, 1, 1), LocalDate.of(2026, 12, 5));
        assertEquals("2025-12-05 ~ 2026-12-05", oversized.getWindowLabel());
        assertEquals("month", oversized.getTrendData().getGranularity());
        assertEquals(13, oversized.getTrendData().getDates().size());
    }

    /**
     * 卡片下钻链接里的状态集合必须与统计服务分桶同一套枚举值，
     * 少带一个桶就是「卡片写着 8，点进去只有 5」
     */
    @Test
    void cardRoutesCarryExactlyTheStatusesTheCountsUsed() {
        when(inquiryOrderService.getStatistics()).thenReturn(InquiryStatisticsDTO.builder().inquiringCount(4).build());
        when(purchaseOrderService.getStatistics()).thenReturn(PurchaseOrderStatisticsDTO.builder()
                .pendingAudit(1L).pendingPicking(2L).pendingReceive(3L).abnormal(4L).build());
        when(dashboardMapper.countWarehouseBacklog()).thenReturn(List.of(
                backlogRow("wms_inbound", 7), backlogRow("replenishment", 3)));
        when(dashboardMapper.sumInventoryAmount()).thenReturn(new BigDecimal("12345.60"));

        Map<String, DashboardStatCardDTO> byType = index(
                service.getStatistics(WINDOW_START, WINDOW_END).getCards());

        assertEquals("/purchase-request?status=" + StatusEnum.AuditStatus.PENDING_AUDIT.getValue(),
                byType.get("purchase_request").getRoute());
        assertEquals("/inquiry?status=" + StatusEnum.InquiryStatus.PENDING_QUOTE.getValue(),
                byType.get("inquiry_order").getRoute());
        assertEquals("/purchase-order?statuses=" + StatusEnum.PurchaseOrderStatus.PENDING_AUDIT.getValue(),
                byType.get("purchase_order_audit").getRoute());
        assertEquals("/purchase-order?statuses=" + StatusEnum.PurchaseOrderStatus.PENDING_DELIVERY.getValue()
                        + "," + StatusEnum.PurchaseOrderStatus.PICKING.getValue(),
                byType.get("purchase_order_picking").getRoute());
        assertEquals("/purchase-order?statuses=" + StatusEnum.PurchaseOrderStatus.STORE_PENDING_RECEIVE.getValue()
                        + "," + StatusEnum.PurchaseOrderStatus.PARTIALLY_RECEIVED.getValue(),
                byType.get("purchase_order_receive").getRoute());
        assertEquals("/purchase-order?statuses=" + StatusEnum.PurchaseOrderStatus.ABNORMAL.getValue()
                        + "," + StatusEnum.PurchaseOrderStatus.PARTIALLY_ABNORMAL.getValue(),
                byType.get("purchase_order_abnormal").getRoute());
        assertEquals("/wms/inbound?status=" + StatusEnum.WmsInboundStatus.PENDING_RECEIPT.getValue(),
                byType.get("wms_inbound").getRoute());
        assertEquals("/wms/outbound?status=" + StatusEnum.WmsOutboundStatus.PENDING_AUDIT.getValue(),
                byType.get("wms_outbound").getRoute());
        assertEquals("/wms/stocktake?status=" + StatusEnum.WmsStocktakeStatus.PENDING_AUDIT.getValue(),
                byType.get("wms_stocktake").getRoute());
        assertEquals("/wms/transfer?status=" + StatusEnum.WmsTransferStatus.PENDING_RECEIPT.getValue(),
                byType.get("wms_transfer").getRoute());
        assertEquals(4L, byType.get("inquiry_order").getValue().longValue());
        assertEquals(7L, byType.get("wms_inbound").getValue().longValue());
        // 计数缺行按 0 处理，不能因为某类没数据就让卡片露出空值
        assertEquals(0L, byType.get("wms_outbound").getValue().longValue());
        assertEquals(3L, byType.get("replenishment").getValue().longValue());
        assertEquals("/replenishment?status=1", byType.get("replenishment").getRoute());
        assertEquals(new BigDecimal("12345.60"), byType.get("stock_amount").getValue());
        assertEquals("money", byType.get("stock_amount").getFormat());
        assertEquals("/wms/inventory", byType.get("stock_amount").getRoute());
    }

    /** 销售六张卡直接复用毛利报表服务：负毛利要换成救火色，否则亏钱看着像赚钱 */
    @Test
    void salesCardsMirrorTheMarginReportAndItsWindow() {
        SaleMarginReportDTO margin = new SaleMarginReportDTO();
        margin.setSalesAmount(new BigDecimal("1000.00"));
        margin.setRefundAmount(new BigDecimal("100.00"));
        margin.setNetSalesAmount(new BigDecimal("900.00"));
        margin.setNetCostAmount(new BigDecimal("1200.00"));
        margin.setGrossProfit(new BigDecimal("-300.00"));
        margin.setGrossRate(new BigDecimal("-33.33"));
        when(saleMarginService.report(any())).thenReturn(margin);

        Map<String, DashboardStatCardDTO> byType = index(
                service.getStatistics(WINDOW_START, WINDOW_END).getCards());

        assertEquals(new BigDecimal("1000.00"), byType.get("sales_amount").getValue());
        assertEquals("percent", byType.get("gross_rate").getFormat());
        assertEquals("#f04438", byType.get("gross_profit").getColor());
        String route = "/sales/report?startTime=2026-12-01 00:00:00&endTime=2026-12-03 23:59:59";
        assertEquals(route, byType.get("net_sales").getRoute());
        assertEquals(route, byType.get("gross_rate").getRoute());
    }

    /**
     * 毛利块取数成功却没有净销售额时，比率按定义没有值，这跟「那块没取到」是两件事：
     * 脚注必须是算不出的原因，界面才不会把它换成「这次没取到」，读者也不会以为服务有问题
     */
    @Test
    void undefinedGrossRateSaysThereWasNoNetSalesInsteadOfAFailedLoad() {
        SaleMarginReportDTO margin = new SaleMarginReportDTO();
        margin.setSalesAmount(BigDecimal.ZERO);
        margin.setRefundAmount(BigDecimal.ZERO);
        margin.setNetSalesAmount(BigDecimal.ZERO);
        margin.setNetCostAmount(BigDecimal.ZERO);
        margin.setGrossProfit(BigDecimal.ZERO);
        when(saleMarginService.report(any())).thenReturn(margin);

        DashboardDTO dto = service.getStatistics(WINDOW_START, WINDOW_END);
        Map<String, DashboardStatCardDTO> byType = index(dto.getCards());

        assertFalse(dto.getDegradedModules().contains("margin"), dto.getDegradedModules().toString());
        assertNull(byType.get("gross_rate").getValue());
        assertEquals("期间净销售额不大于 0，算不出比例", byType.get("gross_rate").getFooter());
        assertEquals(0, byType.get("sales_amount").getValue().compareTo(BigDecimal.ZERO));
    }

    /**
     * 单块失败只让那块空着：值置 null 让界面显示占位而不是 0，
     * 把「报表服务超时」显示成「本期卖了 0 元」比留白更糟
     */
    @Test
    void oneFailingBlockBlanksOnlyItsOwnCards() {
        when(dashboardMapper.countPendingRequests(any())).thenThrow(new RuntimeException("要货统计挂了"));
        when(saleMarginService.report(any())).thenThrow(new RuntimeException("毛利报表挂了"));
        when(dashboardMapper.countWarehouseBacklog()).thenReturn(List.of(backlogRow("wms_inbound", 2)));

        DashboardDTO dto = service.getStatistics(WINDOW_START, WINDOW_END);
        Map<String, DashboardStatCardDTO> byType = index(dto.getCards());

        assertTrue(dto.getDegraded());
        assertTrue(dto.getDegradedModules().contains("pending_requests"), dto.getDegradedModules().toString());
        assertTrue(dto.getDegradedModules().contains("margin"), dto.getDegradedModules().toString());
        assertFalse(dto.getDegradedModules().contains("warehouse_backlog"));
        assertNull(byType.get("purchase_request").getValue());
        assertNull(byType.get("sales_amount").getValue());
        assertEquals(2L, byType.get("wms_inbound").getValue().longValue());
        assertTrue(dto.getPendingList().isEmpty());
    }

    /** 十类待办都要有落点：SQL 新增一档而 PENDING_ACTIONS 忘了配，行会被静默丢掉 */
    @Test
    void everyPendingDocTypeResolvesToAnActionAndUnknownOnesAreDropped() {
        List<DashboardPendingRowDTO> rows = new ArrayList<>();
        for (String docType : PENDING_DOC_TYPES) {
            rows.add(pendingRow(docType, "0", null, LocalDateTime.now(), null));
        }
        rows.add(pendingRow("ghost_type", "0", null, LocalDateTime.now(), null));
        when(dashboardMapper.listPendingRows(anyInt())).thenReturn(rows);

        List<DashboardPendingItemDTO> items = service.getStatistics(WINDOW_START, WINDOW_END).getPendingList();

        assertEquals(PENDING_DOC_TYPES.stream().sorted().toList(),
                items.stream().map(DashboardPendingItemDTO::getDocType).sorted().toList());
        for (DashboardPendingItemDTO item : items) {
            assertFalse(item.getCategory() == null || item.getCategory().isEmpty(), item.getDocType());
            assertFalse(item.getRoute() == null || item.getRoute().isEmpty(), item.getDocType());
            assertFalse(item.getNextStep() == null || item.getNextStep().isEmpty(), item.getDocType());
        }
    }

    /** 紧急在前、同档里等得最久的在前：打开首页第一屏就是今天要清的那几行 */
    @Test
    void urgentItemsComeFirstAndTheLongestWaitWinsWithinATier() {
        LocalDateTime now = LocalDateTime.now();
        when(dashboardMapper.listPendingRows(anyInt())).thenReturn(List.of(
                pendingRow("wms_inbound", "0", null, now, null),
                pendingRow("wms_outbound", "0", null, now.minusDays(9), null),
                pendingRow("purchase_order_abnormal", "6", null, now.minusHours(1), null),
                pendingRow("purchase_request", "0", "URGENT", now.minusDays(1), null),
                pendingRow("inquiry_order", "0", null, now.plusDays(5).withHour(9), now.minusDays(2), null)));

        List<DashboardPendingItemDTO> items = service.getStatistics(WINDOW_START, WINDOW_END).getPendingList();

        assertEquals(List.of("wms_outbound", "purchase_request", "purchase_order_abnormal", "inquiry_order",
                "wms_inbound"), items.stream().map(DashboardPendingItemDTO::getDocType).toList());
        assertEquals(List.of("urgent", "urgent", "urgent", "routine", "routine"),
                items.stream().map(DashboardPendingItemDTO::getSeverity).toList());
        assertEquals("已挂 9 天", items.get(0).getReason());
        assertEquals("今天提交", items.get(4).getReason());
    }

    /** 询价截止日是唯一能让待办变红的时间线索：过期与今天到期都算紧急，未设截止日要说清楚 */
    @Test
    void deadlineDrivesBothSeverityAndTheReasonText() {
        LocalDateTime now = LocalDateTime.now();
        when(dashboardMapper.listPendingRows(anyInt())).thenReturn(List.of(
                pendingRow("inquiry_order", "0", null, now.minusDays(2), now, null),
                pendingRow("inquiry_order", "0", null, now, now, null),
                pendingRow("inquiry_order", "0", null, null, now, null)));

        List<DashboardPendingItemDTO> items = service.getStatistics(WINDOW_START, WINDOW_END).getPendingList();

        assertEquals(List.of("urgent", "urgent", "routine"),
                items.stream().map(DashboardPendingItemDTO::getSeverity).toList());
        assertTrue(items.get(0).getReason().contains("已过期 2 天"), items.get(0).getReason());
        assertTrue(items.get(1).getReason().contains("今天到期"), items.get(1).getReason());
        assertEquals("未设报价截止日", items.get(2).getReason());
    }

    /** 补货建议没有单号，界面靠建议量说明为什么挂着；门店标了紧急的要货单把等待天数一起写出来 */
    @Test
    void reasonTextCarriesTheNumberThatMadeTheRowWorthShowing() {
        LocalDateTime now = LocalDateTime.now();
        DashboardPendingRowDTO urgentRequest = pendingRow("purchase_request", "0", "EMERGENCY",
                now.minusDays(1), null);
        DashboardPendingRowDTO suggestion = pendingRow("replenishment", "1", null, now,
                new BigDecimal("12.50"));
        when(dashboardMapper.listPendingRows(anyInt())).thenReturn(List.of(suggestion, urgentRequest));

        List<DashboardPendingItemDTO> items = service.getStatistics(WINDOW_START, WINDOW_END).getPendingList();

        assertEquals(List.of("purchase_request", "replenishment"),
                items.stream().map(DashboardPendingItemDTO::getDocType).toList());
        assertEquals("待审核", items.get(0).getStatus());
        assertEquals("门店标了紧急 · 已挂 1 天", items.get(0).getReason());
        assertEquals("待处理", items.get(1).getStatus());
        assertEquals("建议补货 12.5", items.get(1).getReason());
    }

    /**
     * 没有单据的日期也要占一格，否则横轴把断档压缩成连续增长；
     * 落在窗口外的桶一律丢弃，别让它把补好的 0 顶掉
     */
    @Test
    void trendKeepsEveryBucketOfTheWindowAndDropsStrays() {
        when(dashboardMapper.getTrendData(any(), any(), anyBoolean(), anyBoolean())).thenReturn(List.of(
                trendRow("12-02", 4, "100.00"), trendRow("99-99", 9, "999.00")));

        DashboardDTO dto = service.getStatistics(WINDOW_START, WINDOW_END);

        assertEquals(List.of("12-01", "12-02", "12-03"), dto.getTrendData().getDates());
        assertEquals(List.of(0, 4, 0), dto.getTrendData().getQuantities());
        assertEquals(0, new BigDecimal("100.00").compareTo(dto.getTrendData().getAmounts().get(1)));
        assertEquals(0, dto.getTrendData().getAmounts().get(0).compareTo(BigDecimal.ZERO));
        assertEquals("day", dto.getTrendData().getGranularity());
        verify(dashboardMapper).getTrendData(WINDOW_START.atStartOfDay(), WINDOW_END.atTime(LocalTime.MAX),
                false, false);
    }

    /** 跨自然年的按日区间必须带年份分桶，否则两个 12-05 并进同一格、12 月还会排到 1 月后面 */
    @Test
    void dailyBucketsAcrossAYearBoundaryCarryTheYear() {
        LocalDate start = LocalDate.of(2025, 12, 30);
        LocalDate end = LocalDate.of(2026, 1, 2);
        when(dashboardMapper.getTrendData(any(), any(), anyBoolean(), anyBoolean())).thenReturn(List.of());

        DashboardDTO dto = service.getStatistics(start, end);

        assertEquals(List.of("2025-12-30", "2025-12-31", "2026-01-01", "2026-01-02"),
                dto.getTrendData().getDates());
        assertEquals("day", dto.getTrendData().getGranularity());
        verify(dashboardMapper).getTrendData(start.atStartOfDay(), end.atTime(LocalTime.MAX), false, true);
    }

    /** 超过两个月改按月聚合，否则横轴要摆下上百个刻度 */
    @Test
    void longWindowsSwitchToMonthlyBuckets() {
        LocalDate start = LocalDate.of(2026, 4, 1);
        LocalDate end = LocalDate.of(2026, 6, 30);
        when(dashboardMapper.getTrendData(any(), any(), anyBoolean(), anyBoolean())).thenReturn(List.of());

        DashboardDTO dto = service.getStatistics(start, end);

        assertEquals("month", dto.getTrendData().getGranularity());
        assertEquals(List.of("2026-04", "2026-05", "2026-06"), dto.getTrendData().getDates());
        verify(dashboardMapper).getTrendData(start.atStartOfDay(), end.atTime(LocalTime.MAX), true, false);
    }

    /** 品类占比取自报表中心，且只留金额大于 0 的类，否则饼图里会出现占 0 的一块 */
    @Test
    void categorySliceReusesTheReportCenterAndSkipsNonPositiveAmounts() {
        when(reportService.getPurchaseStats(WINDOW_START, WINDOW_END)).thenReturn(PurchaseStatsDTO.builder()
                .records(List.of(
                        categoryRow("蔬菜", "500.00", 3),
                        categoryRow("饮料", "0.00", 1),
                        categoryRow(null, "300.00", 2),
                        categoryRow("肉禽", "300.00", 2)))
                .build());

        List<DashboardCategoryItemDTO> items = service.getStatistics(WINDOW_START, WINDOW_END).getCategoryData();

        assertEquals(List.of("蔬菜", "肉禽"), items.stream().map(DashboardCategoryItemDTO::getName).toList());
        assertEquals(3, items.get(0).getOrderCount());
    }

    /** 趋势查询失败不能让首页 500：刻度照旧补齐，只把这一块记进降级名单 */
    @Test
    void trendFailureDegradesOnlyTheTrendBlock() {
        when(dashboardMapper.getTrendData(any(), any(), anyBoolean(), anyBoolean()))
                .thenThrow(new RuntimeException("趋势查询挂了"));

        DashboardDTO dto = service.getStatistics(WINDOW_START, WINDOW_END);

        assertTrue(dto.getDegradedModules().contains("trend"));
        assertFalse(dto.getDegradedModules().contains("category"));
        assertEquals(List.of("12-01", "12-02", "12-03"), dto.getTrendData().getDates());
        assertEquals(List.of(0, 0, 0), dto.getTrendData().getQuantities());
    }

    private static Map<String, Object> backlogRow(String docType, long count) {
        Map<String, Object> row = new HashMap<>();
        row.put("docType", docType);
        row.put("cnt", count);
        return row;
    }

    private static Map<String, Object> trendRow(String bucket, int quantity, String amount) {
        Map<String, Object> row = new HashMap<>();
        row.put("bucket", bucket);
        row.put("quantity", quantity);
        row.put("amount", new BigDecimal(amount));
        return row;
    }

    private static PurchaseStatsDTO.CategoryRecord categoryRow(String category, String amount, Integer orders) {
        return PurchaseStatsDTO.CategoryRecord.builder()
                .category(category).amount(new BigDecimal(amount)).orderCount(orders).build();
    }

    private static DashboardPendingRowDTO pendingRow(String docType, String statusCode, String urgentLevel,
                                                     LocalDateTime createTime, BigDecimal suggestedQty) {
        return pendingRow(docType, statusCode, urgentLevel, null, createTime, suggestedQty);
    }

    private static DashboardPendingRowDTO pendingRow(String docType, String statusCode, String urgentLevel,
                                                     LocalDateTime deadline, LocalDateTime createTime,
                                                     BigDecimal suggestedQty) {
        return DashboardPendingRowDTO.builder()
                .docType(docType)
                .businessId(1L)
                .code("NO-1")
                .subject("样本")
                .statusCode(statusCode)
                .urgentLevel(urgentLevel)
                .deadline(deadline)
                .suggestedQty(suggestedQty)
                .createTime(createTime)
                .build();
    }

    private static Map<String, DashboardStatCardDTO> index(List<DashboardStatCardDTO> cards) {
        Map<String, DashboardStatCardDTO> byType = new HashMap<>();
        for (DashboardStatCardDTO card : cards) {
            byType.put(card.getType(), card);
        }
        return byType;
    }
}
