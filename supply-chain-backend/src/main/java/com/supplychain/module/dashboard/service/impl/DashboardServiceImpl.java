package com.supplychain.module.dashboard.service.impl;

import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.dashboard.dto.DashboardCategoryItemDTO;
import com.supplychain.module.dashboard.dto.DashboardDTO;
import com.supplychain.module.dashboard.dto.DashboardPendingItemDTO;
import com.supplychain.module.dashboard.dto.DashboardPendingRowDTO;
import com.supplychain.module.dashboard.dto.DashboardStatCardDTO;
import com.supplychain.module.dashboard.dto.DashboardTrendDataDTO;
import com.supplychain.module.dashboard.mapper.DashboardMapper;
import com.supplychain.module.dashboard.service.DashboardService;
import com.supplychain.module.inquiry.dto.InquiryStatisticsDTO;
import com.supplychain.module.inquiry.service.InquiryOrderService;
import com.supplychain.module.purchase.dto.PurchaseOrderStatisticsDTO;
import com.supplychain.module.purchase.service.PurchaseOrderService;
import com.supplychain.module.report.dto.PurchaseStatsDTO;
import com.supplychain.module.report.service.ReportService;
import com.supplychain.module.sales.dto.SaleMarginReportDTO;
import com.supplychain.module.sales.service.SaleMarginService;
import com.supplychain.module.sales.vo.SaleMarginQueryVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * 首页看板 Service 实现
 * 提供分组统计卡片、待办事项、采购趋势和品类金额分布
 *
 * @author supply-chain
 * @since 2026-06-02
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DashboardServiceImpl implements DashboardService {

    private final DashboardMapper dashboardMapper;
    private final PurchaseOrderService purchaseOrderService;
    private final InquiryOrderService inquiryOrderService;
    private final ReportService reportService;
    private final SaleMarginService saleMarginService;

    /** 区间跨度上限，再长的窗口在首页已经读不出东西，报表中心才是它的落点 */
    private static final int MAX_WINDOW_DAYS = 366;
    /** 超过该天数改按月聚合，否则横轴要摆下上百个刻度 */
    private static final int MONTH_GRANULARITY_DAYS = 62;
    /** 每类待办取最早的条数，宁可少而准 */
    private static final int PENDING_ROWS_PER_TYPE = 2;
    /** 待办挂过三天才算紧急，一天的往返属于正常节奏 */
    private static final int URGENT_AFTER_DAYS = 3;

    private static final String GROUP_PURCHASE = "purchase";
    private static final String GROUP_WMS = "wms";
    private static final String GROUP_SALES = "sales";

    private static final String FORMAT_COUNT = "count";
    private static final String FORMAT_MONEY = "money";
    private static final String FORMAT_PERCENT = "percent";

    /** 橙=要人点头才往下走，蓝=履约推进中，红=要人救火，青=资产，绿=正毛利 */
    private static final String COLOR_PENDING = "#f79009";
    private static final String COLOR_FLOW = "#006be6";
    private static final String COLOR_ABNORMAL = "#f04438";
    private static final String COLOR_STOCK = "#3cc4b1";
    private static final String COLOR_PROFIT = "#12b76a";
    private static final String COLOR_NET_SALES = "#6172f3";
    private static final String COLOR_COST = "#667085";

    private static final String SEVERITY_URGENT = "urgent";
    private static final String SEVERITY_ROUTINE = "routine";

    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter SECOND_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter DAY_BUCKET_FORMATTER = DateTimeFormatter.ofPattern("MM-dd");
    private static final DateTimeFormatter DAY_WITH_YEAR_BUCKET_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter MONTH_BUCKET_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM");
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter DEADLINE_FORMATTER = DateTimeFormatter.ofPattern("MM-dd HH:mm");

    /** 采购单卡片的下钻桶与采购履约页的统计卡逐桶对齐，跨状态的桶必须整串带上 */
    private static final String ORDER_PICKING_STATUSES =
            StatusEnum.PurchaseOrderStatus.PENDING_DELIVERY.getValue() + ","
                    + StatusEnum.PurchaseOrderStatus.PICKING.getValue();
    private static final String ORDER_RECEIVING_STATUSES =
            StatusEnum.PurchaseOrderStatus.STORE_PENDING_RECEIVE.getValue() + ","
                    + StatusEnum.PurchaseOrderStatus.PARTIALLY_RECEIVED.getValue();
    private static final String ORDER_ABNORMAL_STATUSES =
            StatusEnum.PurchaseOrderStatus.ABNORMAL.getValue() + ","
                    + StatusEnum.PurchaseOrderStatus.PARTIALLY_ABNORMAL.getValue();

    private static final String SEPARATOR = " · ";

    /**
     * 获取首页看板数据。窗口先收敛成合法区间，再按数据块分别取数：
     * 任一块失败只让那块显示为空并记进 degradedModules，不把整页打成空白
     *
     * @param startDate 统计起始日期，为空取结束日所在月首日
     * @param endDate   统计结束日期，为空取今天
     * @return 首页看板数据
     */
    @Override
    public DashboardDTO getStatistics(LocalDate startDate, LocalDate endDate) {
        Window window = normalizeWindow(startDate, endDate);
        List<String> degradedModules = new ArrayList<>();

        List<DashboardStatCardDTO> cards = new ArrayList<>();
        cards.addAll(buildPurchaseCards(degradedModules));
        cards.addAll(buildWarehouseCards(degradedModules));
        cards.addAll(buildSalesCards(window, degradedModules));

        DashboardDTO dto = DashboardDTO.builder()
                .cards(cards)
                .pendingList(buildPendingList(degradedModules))
                .trendData(buildTrendData(window, degradedModules))
                .categoryData(buildCategoryData(window, degradedModules))
                .windowLabel(window.label())
                .degraded(!degradedModules.isEmpty())
                .degradedModules(degradedModules)
                .build();
        if (!degradedModules.isEmpty()) {
            log.warn("[首页看板] 以下数据块取数失败: {}", degradedModules);
        }
        return dto;
    }

    /**
     * 倒挂的区间调过来，超过上限的从结束日往前截，保证界面拿到的窗口一定能读
     */
    private Window normalizeWindow(LocalDate startDate, LocalDate endDate) {
        LocalDate today = LocalDate.now();
        LocalDate end = endDate != null ? endDate : today;
        LocalDate start = startDate != null ? startDate : end.withDayOfMonth(1);
        if (start.isAfter(end)) {
            LocalDate swap = start;
            start = end;
            end = swap;
        }
        if (ChronoUnit.DAYS.between(start, end) + 1 > MAX_WINDOW_DAYS) {
            start = end.minusDays(MAX_WINDOW_DAYS - 1L);
        }
        return new Window(start, end);
    }

    /**
     * 采购业务卡片：待办数量取自各模块自己的统计服务，保证卡片与它下钻过去的列表页是同一个数
     */
    private List<DashboardStatCardDTO> buildPurchaseCards(List<String> degradedModules) {
        Long pendingRequests = loadModule("pending_requests", degradedModules,
                () -> dashboardMapper.countPendingRequests(StatusEnum.AuditStatus.PENDING_AUDIT.getValue()));
        InquiryStatisticsDTO inquiry = loadModule("inquiry_backlog", degradedModules,
                inquiryOrderService::getStatistics);
        PurchaseOrderStatisticsDTO orders = loadModule("purchase_backlog", degradedModules,
                purchaseOrderService::getStatistics);

        List<DashboardStatCardDTO> cards = new ArrayList<>();
        cards.add(countCard(GROUP_PURCHASE, "purchase_request", "待审核要货单", pendingRequests, COLOR_PENDING,
                "门店已提交，等总部定夺",
                "/purchase-request?status=" + StatusEnum.AuditStatus.PENDING_AUDIT.getValue()));
        cards.add(countCard(GROUP_PURCHASE, "inquiry_order", "待报价询价单",
                inquiry == null ? null : inquiry.getInquiringCount(), COLOR_PENDING,
                "供应商还没回价",
                "/inquiry?status=" + StatusEnum.InquiryStatus.PENDING_QUOTE.getValue()));
        cards.add(countCard(GROUP_PURCHASE, "purchase_order_audit", "待审核采购单",
                orders == null ? null : orders.getPendingAudit(), COLOR_PENDING,
                "总部直采，审核后才通知供应商",
                "/purchase-order?statuses=" + StatusEnum.PurchaseOrderStatus.PENDING_AUDIT.getValue()));
        cards.add(countCard(GROUP_PURCHASE, "purchase_order_picking", "待配货采购单",
                orders == null ? null : orders.getPendingPicking(), COLOR_FLOW,
                "已审核，供应商尚未开始配货",
                "/purchase-order?statuses=" + ORDER_PICKING_STATUSES));
        cards.add(countCard(GROUP_PURCHASE, "purchase_order_receive", "待收货采购单",
                orders == null ? null : orders.getPendingReceive(), COLOR_FLOW,
                "已发货或部分收货，等到仓验收",
                "/purchase-order?statuses=" + ORDER_RECEIVING_STATUSES));
        cards.add(countCard(GROUP_PURCHASE, "purchase_order_abnormal", "履约异常采购单",
                orders == null ? null : orders.getAbnormal(), COLOR_ABNORMAL,
                "需人工受理，处理完才回到履约阶段",
                "/purchase-order?statuses=" + ORDER_ABNORMAL_STATUSES));
        return cards;
    }

    /**
     * 仓储与库存卡片：四张单据表加补货建议一次 UNION 取回，库存金额单独一条聚合
     */
    private List<DashboardStatCardDTO> buildWarehouseCards(List<String> degradedModules) {
        Map<String, Long> backlog = loadModule("warehouse_backlog", degradedModules,
                () -> toBacklogMap(dashboardMapper.countWarehouseBacklog()));
        BigDecimal stockAmount = loadModule("stock_amount", degradedModules, dashboardMapper::sumInventoryAmount);

        List<DashboardStatCardDTO> cards = new ArrayList<>();
        cards.add(countCard(GROUP_WMS, "wms_inbound", "待收货入库单", countOf(backlog, "wms_inbound"), COLOR_FLOW,
                "调拨在途，调入店还没确认", "/wms/inbound?status=" + StatusEnum.WmsInboundStatus.PENDING_RECEIPT.getValue()));
        cards.add(countCard(GROUP_WMS, "wms_outbound", "待审核出库单", countOf(backlog, "wms_outbound"), COLOR_PENDING,
                "审核通过才扣库存", "/wms/outbound?status=" + StatusEnum.WmsOutboundStatus.PENDING_AUDIT.getValue()));
        cards.add(countCard(GROUP_WMS, "wms_stocktake", "待审核盘点单", countOf(backlog, "wms_stocktake"), COLOR_PENDING,
                "差异审核后才落账", "/wms/stocktake?status=" + StatusEnum.WmsStocktakeStatus.PENDING_AUDIT.getValue()));
        cards.add(countCard(GROUP_WMS, "wms_transfer", "待收货调拨单", countOf(backlog, "wms_transfer"), COLOR_FLOW,
                "调出已扣减，调入未入账", "/wms/transfer?status=" + StatusEnum.WmsTransferStatus.PENDING_RECEIPT.getValue()));
        cards.add(countCard(GROUP_WMS, "replenishment", "待处理补货建议", countOf(backlog, "replenishment"), COLOR_PENDING,
                "门店采纳后才变成要货单", "/replenishment?status=1"));
        cards.add(moneyCard(GROUP_WMS, "stock_amount", "库存金额", stockAmount, COLOR_STOCK,
                "在库数量 × 移动加权成本", "/wms/inventory"));
        return cards;
    }

    /**
     * 销售与毛利卡片：直接复用毛利报表服务，首页与报表页出现两个口径就成了对不上账
     */
    private List<DashboardStatCardDTO> buildSalesCards(Window window, List<String> degradedModules) {
        SaleMarginReportDTO margin = loadModule("margin", degradedModules, () -> {
            SaleMarginQueryVO query = new SaleMarginQueryVO();
            query.setStartTime(window.startDateTime());
            query.setEndTime(window.endDateTime());
            return saleMarginService.report(query);
        });

        String route = "/sales/report?startTime=" + window.startDateTime().format(SECOND_FORMATTER)
                + "&endTime=" + window.endDateTime().format(SECOND_FORMATTER);
        BigDecimal profit = margin == null ? null : margin.getGrossProfit();
        String profitColor = profit != null && profit.signum() < 0 ? COLOR_ABNORMAL : COLOR_PROFIT;

        List<DashboardStatCardDTO> cards = new ArrayList<>();
        cards.add(moneyCard(GROUP_SALES, "sales_amount", "期间销售额",
                margin == null ? null : margin.getSalesAmount(), COLOR_FLOW, "折后实收，作废单据不计", route));
        cards.add(moneyCard(GROUP_SALES, "refund_amount", "期间退款",
                margin == null ? null : margin.getRefundAmount(), COLOR_PENDING, "退货单折后金额", route));
        cards.add(moneyCard(GROUP_SALES, "net_sales", "净销售额",
                margin == null ? null : margin.getNetSalesAmount(), COLOR_NET_SALES, "销售额减退款", route));
        cards.add(moneyCard(GROUP_SALES, "net_cost", "净销售成本",
                margin == null ? null : margin.getNetCostAmount(), COLOR_COST, "出库时点成本快照", route));
        cards.add(moneyCard(GROUP_SALES, "gross_profit", "毛利", profit, profitColor, "净销售额减净销售成本", route));
        // 净销售额不大于 0 时比率按定义就没有值，这块空白不是取数失败，脚注要说清是哪一种
        String rateFooter = margin != null && margin.getGrossRate() == null
                ? "期间净销售额不大于 0，算不出比例"
                : "毛利占净销售额比例";
        cards.add(rateCard(GROUP_SALES, "gross_rate", "毛利率",
                margin == null ? null : margin.getGrossRate(), profitColor, rateFooter, route));
        return cards;
    }

    private List<DashboardPendingItemDTO> buildPendingList(List<String> degradedModules) {
        List<DashboardPendingRowDTO> rows = loadModule("pending", degradedModules,
                () -> dashboardMapper.listPendingRows(PENDING_ROWS_PER_TYPE));
        if (rows == null || rows.isEmpty()) {
            return new ArrayList<>();
        }
        LocalDateTime now = LocalDateTime.now();
        List<DashboardPendingItemDTO> items = new ArrayList<>();
        for (DashboardPendingRowDTO row : rows) {
            PendingAction action = PENDING_ACTIONS.get(row.getDocType());
            if (action == null) {
                continue;
            }
            long waitedDays = daysBetween(row.getCreateTime(), now);
            items.add(DashboardPendingItemDTO.builder()
                    .docType(row.getDocType())
                    .businessId(row.getBusinessId())
                    .category(action.category())
                    .code(row.getCode())
                    .subject(row.getSubject())
                    .status(pendingStatusLabel(row))
                    .severity(severityOf(row, waitedDays))
                    .reason(pendingReason(row, waitedDays))
                    .nextStep(action.nextStep())
                    .time(row.getCreateTime() == null ? "" : row.getCreateTime().format(DATE_TIME_FORMATTER))
                    .route(action.route())
                    .build());
        }
        // 紧急在前，同档里等得最久的在前：打开首页第一屏就是今天要清的那几行
        items.sort((a, b) -> {
            int rank = Integer.compare(severityRank(a.getSeverity()), severityRank(b.getSeverity()));
            return rank != 0 ? rank : Objects.toString(a.getTime(), "").compareTo(Objects.toString(b.getTime(), ""));
        });
        return items;
    }

    /**
     * 状态码换成文案；补货建议没有状态枚举，落到默认档
     */
    private String pendingStatusLabel(DashboardPendingRowDTO row) {
        String code = row.getStatusCode();
        return switch (Objects.toString(row.getDocType(), "")) {
            case "purchase_request" -> StatusEnum.AuditStatus.getLabel(code);
            case "inquiry_order" -> StatusEnum.InquiryStatus.getLabel(code);
            case "purchase_order_audit", "purchase_order_picking", "purchase_order_abnormal" ->
                    StatusEnum.PurchaseOrderStatus.getLabel(code);
            case "wms_inbound" -> StatusEnum.WmsInboundStatus.getLabel(code);
            case "wms_outbound" -> StatusEnum.WmsOutboundStatus.getLabel(code);
            case "wms_stocktake" -> StatusEnum.WmsStocktakeStatus.getLabel(code);
            case "wms_transfer" -> StatusEnum.WmsTransferStatus.getLabel(code);
            default -> "待处理";
        };
    }

    private String pendingReason(DashboardPendingRowDTO row, long waitedDays) {
        if ("inquiry_order".equals(row.getDocType())) {
            return deadlineReason(row.getDeadline());
        }
        if ("replenishment".equals(row.getDocType())) {
            BigDecimal qty = row.getSuggestedQty();
            return qty == null ? "补货建议待核对" : "建议补货 " + qty.stripTrailingZeros().toPlainString();
        }
        if ("purchase_request".equals(row.getDocType()) && isUrgentLevel(row.getUrgentLevel())) {
            return "门店标了紧急" + SEPARATOR + waitedText(waitedDays);
        }
        return waitedText(waitedDays);
    }

    private String deadlineReason(LocalDateTime deadline) {
        if (deadline == null) {
            return "未设报价截止日";
        }
        long days = ChronoUnit.DAYS.between(LocalDate.now(), deadline.toLocalDate());
        String shown = deadline.format(DEADLINE_FORMATTER);
        if (days < 0) {
            return "报价截止 " + shown + SEPARATOR + "已过期 " + Math.abs(days) + " 天";
        }
        if (days == 0) {
            return "报价截止 " + shown + SEPARATOR + "今天到期";
        }
        return "报价截止 " + shown + SEPARATOR + "还剩 " + days + " 天";
    }

    private String waitedText(long waitedDays) {
        return waitedDays <= 0 ? "今天提交" : "已挂 " + waitedDays + " 天";
    }

    private String severityOf(DashboardPendingRowDTO row, long waitedDays) {
        String docType = row.getDocType();
        if ("purchase_order_abnormal".equals(docType)) {
            return SEVERITY_URGENT;
        }
        if ("inquiry_order".equals(docType)) {
            LocalDateTime deadline = row.getDeadline();
            return deadline != null && !deadline.toLocalDate().isAfter(LocalDate.now())
                    ? SEVERITY_URGENT : SEVERITY_ROUTINE;
        }
        if (isUrgentLevel(row.getUrgentLevel())) {
            return SEVERITY_URGENT;
        }
        return waitedDays >= URGENT_AFTER_DAYS ? SEVERITY_URGENT : SEVERITY_ROUTINE;
    }

    private boolean isUrgentLevel(String urgentLevel) {
        return "URGENT".equals(urgentLevel) || "EMERGENCY".equals(urgentLevel);
    }

    private int severityRank(String severity) {
        return SEVERITY_URGENT.equals(severity) ? 0 : 1;
    }

    /**
     * 采购趋势：窗口内按日或按月分桶，没有单据的桶补 0，否则横轴会把断档压缩成连续增长
     */
    private DashboardTrendDataDTO buildTrendData(Window window, List<String> degradedModules) {
        boolean byMonth = window.days() > MONTH_GRANULARITY_DAYS;
        boolean withYear = !byMonth && window.start().getYear() != window.end().getYear();
        List<String> buckets = window.bucketKeys(byMonth, withYear);
        List<Map<String, Object>> rows = loadModule("trend", degradedModules,
                () -> dashboardMapper.getTrendData(window.startDateTime(), window.endDateTime(), byMonth, withYear));

        Map<String, BigDecimal> amountMap = new LinkedHashMap<>();
        Map<String, Integer> quantityMap = new LinkedHashMap<>();
        for (String bucket : buckets) {
            amountMap.put(bucket, BigDecimal.ZERO);
            quantityMap.put(bucket, 0);
        }
        if (rows != null) {
            for (Map<String, Object> row : rows) {
                String bucket = Objects.toString(row.get("bucket"), null);
                if (bucket == null || !amountMap.containsKey(bucket)) {
                    continue;
                }
                amountMap.put(bucket, toDecimal(row.get("amount")));
                quantityMap.put(bucket, toInt(row.get("quantity")));
            }
        }

        List<BigDecimal> amounts = new ArrayList<>();
        List<Integer> quantities = new ArrayList<>();
        for (String bucket : buckets) {
            amounts.add(amountMap.get(bucket));
            quantities.add(quantityMap.get(bucket));
        }
        return DashboardTrendDataDTO.builder()
                .dates(buckets)
                .amounts(amounts)
                .quantities(quantities)
                .granularity(byMonth ? "month" : "day")
                .build();
    }

    /**
     * 品类金额分布取自报表中心的采购统计，首页与报表中心对不上是比数字难看更严重的问题
     */
    private List<DashboardCategoryItemDTO> buildCategoryData(Window window, List<String> degradedModules) {
        PurchaseStatsDTO stats = loadModule("category", degradedModules,
                () -> reportService.getPurchaseStats(window.start(), window.end()));
        if (stats == null || stats.getRecords() == null) {
            return new ArrayList<>();
        }
        List<DashboardCategoryItemDTO> items = new ArrayList<>();
        for (PurchaseStatsDTO.CategoryRecord record : stats.getRecords()) {
            if (record.getCategory() == null || record.getAmount() == null || record.getAmount().signum() <= 0) {
                continue;
            }
            items.add(DashboardCategoryItemDTO.builder()
                    .name(record.getCategory())
                    .value(record.getAmount())
                    .orderCount(record.getOrderCount())
                    .build());
        }
        return items;
    }

    /**
     * UNION 结果按 docType 收成映射，缺行按 0 处理，不让某个模块没数据变成空值
     */
    private Map<String, Long> toBacklogMap(List<Map<String, Object>> rows) {
        if (rows == null) {
            return Collections.emptyMap();
        }
        Map<String, Long> result = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            String docType = Objects.toString(row.get("docType"), null);
            if (docType != null) {
                result.put(docType, toInt(row.get("cnt")).longValue());
            }
        }
        return result;
    }

    private Long countOf(Map<String, Long> backlog, String docType) {
        return backlog == null ? null : backlog.getOrDefault(docType, 0L);
    }

    /**
     * 单块取数失败只影响这一块：记下面板名并把值置空，界面据此显示占位而不是 0
     */
    private <T> T loadModule(String module, List<String> degradedModules, Supplier<T> reader) {
        try {
            return reader.get();
        } catch (Exception e) {
            log.warn("[首页看板] {} 数据块取数失败", module, e);
            degradedModules.add(module);
            return null;
        }
    }

    private DashboardStatCardDTO countCard(String group, String type, String label, Number value,
                                           String color, String footer, String route) {
        return card(group, type, label, FORMAT_COUNT,
                value == null ? null : toDecimal(value), color, footer, route);
    }

    private DashboardStatCardDTO moneyCard(String group, String type, String label, BigDecimal value,
                                           String color, String footer, String route) {
        return card(group, type, label, FORMAT_MONEY, value, color, footer, route);
    }

    private DashboardStatCardDTO rateCard(String group, String type, String label, BigDecimal value,
                                          String color, String footer, String route) {
        return card(group, type, label, FORMAT_PERCENT, value, color, footer, route);
    }

    private DashboardStatCardDTO card(String group, String type, String label, String format, BigDecimal value,
                                      String color, String footer, String route) {
        return DashboardStatCardDTO.builder()
                .group(group)
                .type(type)
                .label(label)
                .format(format)
                .value(value)
                .color(color)
                .footer(footer)
                .route(route)
                .build();
    }

    /**
     * SUM 结果的 Java 类型随驱动和精度变化，一律先转字符串再构造，避免 double 丢分位
     */
    private BigDecimal toDecimal(Object value) {
        if (value == null) {
            return BigDecimal.ZERO;
        }
        if (value instanceof BigDecimal decimal) {
            return decimal;
        }
        return new BigDecimal(value.toString());
    }

    private Integer toInt(Object value) {
        return value instanceof Number number ? number.intValue() : 0;
    }

    private long daysBetween(LocalDateTime from, LocalDateTime to) {
        if (from == null) {
            return 0L;
        }
        return ChronoUnit.DAYS.between(from.toLocalDate(), to.toLocalDate());
    }

    /**
     * 看板统计区间，日期边界按整天收敛：起始日零点起到结束日最后一毫秒止
     */
    private record Window(LocalDate start, LocalDate end) {

        long days() {
            return ChronoUnit.DAYS.between(start, end) + 1;
        }

        String label() {
            return start.format(DATE_FORMATTER) + " ~ " + end.format(DATE_FORMATTER);
        }

        LocalDateTime startDateTime() {
            return start.atStartOfDay();
        }

        LocalDateTime endDateTime() {
            return end.atTime(LocalTime.MAX);
        }

        /**
         * 预生成全部刻度，让没有单据的日期也占一格；键的格式与 SQL 里的 DATE_FORMAT 必须一致
         */
        List<String> bucketKeys(boolean byMonth, boolean withYear) {
            List<String> keys = new ArrayList<>();
            if (byMonth) {
                YearMonth last = YearMonth.from(end);
                for (YearMonth month = YearMonth.from(start); !month.isAfter(last); month = month.plusMonths(1)) {
                    keys.add(month.format(MONTH_BUCKET_FORMATTER));
                }
            } else {
                DateTimeFormatter day = withYear ? DAY_WITH_YEAR_BUCKET_FORMATTER : DAY_BUCKET_FORMATTER;
                for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
                    keys.add(date.format(day));
                }
            }
            return keys;
        }
    }

    /**
     * 待办事项的类别、动作与落点，与统计卡片的 type 同一套键，改一处就能同时对上
     */
    private record PendingAction(String category, String nextStep, String route) {
    }

    private static final Map<String, PendingAction> PENDING_ACTIONS = Map.of(
            "purchase_request", new PendingAction("要货审核", "审核或驳回",
                    "/purchase-request?status=" + StatusEnum.AuditStatus.PENDING_AUDIT.getValue()),
            "inquiry_order", new PendingAction("询价催报", "催报价或改期",
                    "/inquiry?status=" + StatusEnum.InquiryStatus.PENDING_QUOTE.getValue()),
            "purchase_order_audit", new PendingAction("采购审核", "审核或作废",
                    "/purchase-order?statuses=" + StatusEnum.PurchaseOrderStatus.PENDING_AUDIT.getValue()),
            "purchase_order_picking", new PendingAction("配货跟进", "催供应商配货",
                    "/purchase-order?statuses=" + ORDER_PICKING_STATUSES),
            "purchase_order_abnormal", new PendingAction("履约异常", "受理并闭环",
                    "/purchase-order?statuses=" + ORDER_ABNORMAL_STATUSES),
            "wms_inbound", new PendingAction("入库跟进", "确认门店入库",
                    "/wms/inbound?status=" + StatusEnum.WmsInboundStatus.PENDING_RECEIPT.getValue()),
            "wms_outbound", new PendingAction("出库审核", "审核出库单",
                    "/wms/outbound?status=" + StatusEnum.WmsOutboundStatus.PENDING_AUDIT.getValue()),
            "wms_stocktake", new PendingAction("盘点审核", "审核盘点差异",
                    "/wms/stocktake?status=" + StatusEnum.WmsStocktakeStatus.PENDING_AUDIT.getValue()),
            "wms_transfer", new PendingAction("调拨跟进", "确认调入收货",
                    "/wms/transfer?status=" + StatusEnum.WmsTransferStatus.PENDING_RECEIPT.getValue()),
            "replenishment", new PendingAction("补货建议", "核对建议，忽略不实项",
                    "/replenishment?status=1"));
}
