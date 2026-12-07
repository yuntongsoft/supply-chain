package com.supplychain.module.report.support;

import com.supplychain.common.ai.AiBizType;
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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 报表语义层问答：模型只做「中文提问 → 受控查询描述」，取数与作答都在服务端。
 * 目录只有现有三张报表的指标，模型报出的目录外编码一律丢弃，因此它既拿不到表名列名，
 * 也没有任何路径把查询扩到报表之外的数据面；答案里的每个数字都由报表接口原样算出后格式化。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReportQaSupport {

    /** READY 是已取到数，OUT_OF_SCOPE 是问题落在目录外，其余取值是 AiErrorCode 名 */
    private static final String READY = "READY";

    private static final String OUT_OF_SCOPE = "OUT_OF_SCOPE";

    /** 模型只允许回答这几个键，多给的键在网关按 outputFields 丢弃 */
    private static final Set<String> OUTPUT_FIELDS = Set.of(
            "dataset", "metrics", "sortMetric", "sortOrder", "topN", "startDate", "endDate", "keyword");

    /** 明细行上限：报表页一屏能读完，也不给模型一个把全表倒出来的机会 */
    private static final int MAX_TOP_N = 20;

    private static final int DEFAULT_TOP_N = 10;

    private static final int DEFAULT_WINDOW_DAYS = 30;

    /** 与 AI 调用记录页同一跨度上限：这三张报表是内存聚合，跨年对比只会把整表拉进堆里 */
    private static final int MAX_WINDOW_DAYS = 366;

    /** 名称过滤词按子串匹配提问，再长就不是过滤词而是模型自己写的话 */
    private static final int MAX_KEYWORD_CHARS = 24;

    private static final List<String> CLAIM_PHRASES = List.of("已导出", "已保存", "已修改", "已删除");

    private final ReportService reportService;
    private final AiGateway aiGateway;

    /**
     * 现问现答：同步等一次模型，本方法不开事务也不写业务表，唯一的写是 ai_task_log，所以接口用 POST。
     */
    public ReportQaDTO ask(ReportAskVO vo) {
        String question = vo.getQuestion().trim();
        AiCallResult result = aiGateway.call(AiCallRequest.builder()
                .task(AiTaskType.REPORT_QA)
                .end(AiEnd.ADMIN)
                .bizType(AiBizType.REPORT)
                .triggerType(AiTrigger.CLICK.code())
                .payload(payload(question))
                .outputFields(OUTPUT_FIELDS)
                .textPhrases(CLAIM_PHRASES)
                .build());
        if (!result.isSuccess()) {
            return failure(question, result);
        }

        Plan plan = plan(question, result, vo.getStartDate(), vo.getEndDate());
        if (plan.dataset() == null) {
            return unanswered(question, result, plan);
        }
        return answered(question, result, plan, normalize(plan.dataset(), plan.start(), plan.end()));
    }

    /**
     * 出网键集合与 AiTaskType.REPORT_QA 的登记白名单一致，AiDataSanitizerTest 钉住这一点。
     * 目录只给编码、中文名称与单位，报表怎么算的这些口径细节留在服务端。
     */
    private Map<String, Object> payload(String question) {
        List<Map<String, Object>> datasets = new ArrayList<>(ReportDataset.values().length);
        for (ReportDataset dataset : ReportDataset.values()) {
            Map<String, Object> node = new LinkedHashMap<>();
            node.put("code", dataset.getCode());
            node.put("name", dataset.getName());
            node.put("summary", catalogRows(dataset.getSummaryMetrics()));
            node.put("detail", catalogRows(dataset.getDetailMetrics()));
            datasets.add(node);
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("question", question);
        payload.put("today", LocalDate.now().toString());
        payload.put("datasets", datasets);
        return payload;
    }

    private List<Map<String, Object>> catalogRows(List<ReportMetric> metrics) {
        List<Map<String, Object>> rows = new ArrayList<>(metrics.size());
        for (ReportMetric metric : metrics) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("code", metric.code());
            row.put("name", metric.name());
            row.put("unit", metric.unit());
            rows.add(row);
        }
        return rows;
    }

    /**
     * 把模型描述收敛成一次可执行的查询：数据集必须在目录里，指标必须在数据集里，
     * 区间不晚于今天也不长于一年，行数按上限截。解析不了的项退回默认，不按最宽范围放行。
     */
    private Plan plan(String question, AiCallResult result, LocalDate fallbackStart, LocalDate fallbackEnd) {
        List<String> notes = new ArrayList<>(3);
        List<String> requested = metricCodes(result.listValue("metrics"));
        ReportDataset dataset = ReportDataset.of(result.stringValue("dataset"));
        if (dataset == null) {
            dataset = ReportDataset.containing(requested);
        }
        LocalDate[] window = window(result, fallbackStart, fallbackEnd, notes);
        if (dataset == null) {
            return new Plan(null, List.of(), List.of(), null, null, false, DEFAULT_TOP_N,
                    window[0], window[1], notes);
        }

        List<String> summaryCodes = new ArrayList<>();
        List<String> detailCodes = new ArrayList<>();
        int dropped = 0;
        for (String code : requested) {
            if (dataset.metric(code) == null) {
                dropped++;
            } else if (dataset.isDetail(code)) {
                detailCodes.add(code);
            } else {
                summaryCodes.add(code);
            }
        }
        String sortCode = trimToNull(result.stringValue("sortMetric"));
        String keyword = keyword(question, result, notes);
        boolean rowsWanted = !detailCodes.isEmpty() || keyword != null || sortCode != null
                || result.decimalValue("topN") != null;
        if (dropped > 0) {
            notes.add("有 " + dropped + " 个指标不在现有报表口径里，已忽略");
        }
        if (summaryCodes.isEmpty() && detailCodes.isEmpty()) {
            // 一个编码都没落进目录时先答汇总，别让一句正常提问只得到「不支持」
            summaryCodes.addAll(dataset.summaryCodes());
        }
        if (detailCodes.isEmpty() && rowsWanted) {
            detailCodes.addAll(dataset.detailCodes());
        }

        ReportMetric sortMetric = dataset.metric(sortCode);
        if (sortMetric == null || !dataset.isDetail(sortMetric.code())) {
            sortMetric = dataset.metric(dataset.getDefaultSortMetric());
        }
        return new Plan(dataset, summaryCodes, detailCodes, keyword, sortMetric,
                isAscending(result.stringValue("sortOrder")), topN(result.decimalValue("topN"), notes),
                window[0], window[1], notes);
    }

    private List<String> metricCodes(List<Object> raw) {
        List<String> codes = new ArrayList<>(raw.size());
        for (Object element : raw) {
            String code = trimToNull(element == null ? null : String.valueOf(element));
            if (code != null && !codes.contains(code)) {
                codes.add(code);
            }
        }
        return codes;
    }

    /**
     * 区间优先级：提问点明的时间 > 页面当前筛选 > 近 30 天。
     * 页面区间作为默认值传上来，是为了让「屏幕上这个数是多少」与报表页给出的数一致。
     */
    private LocalDate[] window(AiCallResult result, LocalDate fallbackStart, LocalDate fallbackEnd,
                               List<String> notes) {
        LocalDate today = LocalDate.now();
        LocalDate end = parseDate(result.stringValue("endDate"));
        LocalDate start = parseDate(result.stringValue("startDate"));
        if (end == null && start == null) {
            end = fallbackEnd == null ? today : min(fallbackEnd, today);
            start = fallbackStart == null ? end.minusDays(DEFAULT_WINDOW_DAYS - 1L) : fallbackStart;
            if (start.isAfter(end)) {
                start = end;
            }
            if (ChronoUnit.DAYS.between(start, end) >= MAX_WINDOW_DAYS) {
                start = end.minusDays(MAX_WINDOW_DAYS - 1L);
                notes.add("页面筛选跨度超过一年，已按 " + MAX_WINDOW_DAYS + " 天收敛");
            } else {
                // 答案开头那句区间读起来像是提问里点明的，实际上这区间是从页面或默认值来的
                notes.add(fallbackStart == null
                        ? "提问没有点明时间，按最近 " + DEFAULT_WINDOW_DAYS + " 天统计"
                        : "提问没有点明时间，按页面当前筛选区间统计");
            }
            return new LocalDate[]{start, end};
        }
        if (end != null && end.isAfter(today)) {
            end = today;
            notes.add("结束日期晚于今天，已按今天收敛");
        }
        if (end == null) {
            end = today;
        }
        if (start == null) {
            start = end.minusDays(DEFAULT_WINDOW_DAYS - 1L);
        }
        if (start.isAfter(end)) {
            start = end;
        }
        if (ChronoUnit.DAYS.between(start, end) >= MAX_WINDOW_DAYS) {
            start = end.minusDays(MAX_WINDOW_DAYS - 1L);
            notes.add("统计跨度超过一年，已按 " + MAX_WINDOW_DAYS + " 天收敛");
        }
        return new LocalDate[]{start, end};
    }

    /**
     * 过滤词只认提问里出现过的原文：模型凭常识补一个门店名出来时，拿它去过滤会让答案像是
     * 「查过没有」，而实际是查错了对象。
     */
    private String keyword(String question, AiCallResult result, List<String> notes) {
        String raw = trimToNull(result.stringValue("keyword"));
        if (raw == null) {
            return null;
        }
        if (raw.length() > MAX_KEYWORD_CHARS || !question.toLowerCase().contains(raw.toLowerCase())) {
            notes.add("名称过滤词与提问对不上，已按全部记录统计");
            return null;
        }
        return raw;
    }

    private int topN(BigDecimal value, List<String> notes) {
        if (value == null) {
            return DEFAULT_TOP_N;
        }
        int wanted = value.intValue();
        if (wanted > MAX_TOP_N) {
            notes.add("明细行数按 " + MAX_TOP_N + " 行上限收敛");
            return MAX_TOP_N;
        }
        return Math.max(wanted, 1);
    }

    private ReportView normalize(ReportDataset dataset, LocalDate start, LocalDate end) {
        return switch (dataset) {
            case STORE -> storeView(start, end);
            case PURCHASE -> purchaseView(start, end);
            case SUPPLIER -> supplierView(start, end);
        };
    }

    /** 逐字对应 StoreStatsDTO 的 stats 与 records，不在这里重算任何口径 */
    private ReportView storeView(LocalDate start, LocalDate end) {
        StoreStatsDTO data = reportService.getStoreStats(start, end);
        StoreStatsDTO.Stats stats = data == null ? null : data.getStats();
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("activeStoreCount", stats == null ? null : stats.getActiveStoreCount());
        summary.put("totalRequestCount", stats == null ? null : stats.getTotalRequestCount());
        summary.put("totalAmount", stats == null ? null : stats.getTotalAmount());
        summary.put("fulfillmentRate", stats == null ? null : stats.getFulfillmentRate());

        List<RawRow> rows = new ArrayList<>();
        for (StoreStatsDTO.StoreRecord record : safe(data == null ? null : data.getRecords())) {
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("requestCount", record.getRequestCount());
            values.put("amount", record.getAmount());
            values.put("orderCount", record.getOrderCount());
            rows.add(new RawRow(record.getName(), values));
        }
        return new ReportView(summary, rows);
    }

    private ReportView purchaseView(LocalDate start, LocalDate end) {
        PurchaseStatsDTO data = reportService.getPurchaseStats(start, end);
        PurchaseStatsDTO.Stats stats = data == null ? null : data.getStats();
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalAmount", stats == null ? null : stats.getTotalAmount());
        summary.put("totalOrderCount", stats == null ? null : stats.getTotalOrderCount());
        summary.put("categoryCount", stats == null ? null : stats.getCategoryCount());
        summary.put("abnormalRate", stats == null ? null : stats.getAbnormalRate());

        List<RawRow> rows = new ArrayList<>();
        for (PurchaseStatsDTO.CategoryRecord record : safe(data == null ? null : data.getRecords())) {
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("amount", record.getAmount());
            values.put("orderCount", record.getOrderCount());
            values.put("supplierCount", record.getSupplierCount());
            rows.add(new RawRow(record.getCategory(), values));
        }
        return new ReportView(summary, rows);
    }

    private ReportView supplierView(LocalDate start, LocalDate end) {
        SupplierStatsDTO data = reportService.getSupplierStats(start, end);
        SupplierStatsDTO.Stats stats = data == null ? null : data.getStats();
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("activeSupplierCount", stats == null ? null : stats.getActiveSupplierCount());
        summary.put("newSupplierCount", stats == null ? null : stats.getNewSupplierCount());
        summary.put("avgScore", stats == null ? null : stats.getAvgScore());
        summary.put("totalQuotes", stats == null ? null : stats.getTotalQuotes());
        summary.put("onTimeDeliveryRate", stats == null ? null : stats.getOnTimeDeliveryRate());

        List<RawRow> rows = new ArrayList<>();
        for (SupplierStatsDTO.SupplierRecord record : safe(data == null ? null : data.getRecords())) {
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("quoteCount", record.getQuoteCount());
            values.put("winCount", record.getWinCount());
            values.put("winRate", record.getWinRate());
            values.put("totalAmount", record.getTotalAmount());
            rows.add(new RawRow(record.getName(), values));
        }
        return new ReportView(summary, rows);
    }

    private ReportQaDTO answered(String question, AiCallResult result, Plan plan, ReportView view) {
        List<ReportQaDTO.Value> summary = new ArrayList<>(plan.summaryCodes().size());
        for (String code : plan.summaryCodes()) {
            ReportMetric metric = plan.dataset().metric(code);
            summary.add(value(metric, view.summary().get(code)));
        }
        List<ReportQaDTO.Row> rows = rowOuts(plan, view);
        return ReportQaDTO.builder()
                .question(question)
                .dataset(plan.dataset().getCode())
                .datasetLabel(plan.dataset().getName())
                .dimension(plan.dataset().getDimension())
                .startDate(plan.start())
                .endDate(plan.end())
                .keyword(plan.keyword())
                .summary(summary)
                .rows(rows)
                .sortMetricLabel(rows.isEmpty() ? null : plan.sortMetric().name())
                .sortOrderLabel(rows.isEmpty() ? null : (plan.ascending() ? "升序" : "降序"))
                .answer(answer(plan, summary, rows))
                .notes(plan.notes())
                .aiReason(READY)
                .aiTaskId(result.getAiTaskId())
                .model(result.getModel())
                .rationale(result.getRationale())
                .generatedTime(LocalDateTime.now())
                .build();
    }

    private List<ReportMetric> detailMetrics(Plan plan) {
        List<ReportMetric> metrics = new ArrayList<>(plan.detailCodes().size());
        for (String code : plan.detailCodes()) {
            metrics.add(plan.dataset().metric(code));
        }
        return metrics;
    }

    /**
     * 明细先按过滤词筛，再按排序指标排，最后截前 N 行；
     * 排序指标缺失的行落在末尾，不给它补 0——0 会让一家没有采购的门店看起来像有
     */
    private List<ReportQaDTO.Row> rowOuts(Plan plan, ReportView view) {
        if (plan.detailCodes().isEmpty()) {
            return List.of();
        }
        List<ReportMetric> metrics = detailMetrics(plan);
        List<RawRow> matched = new ArrayList<>();
        for (RawRow row : view.rows()) {
            if (plan.keyword() == null || (row.label() != null && row.label().contains(plan.keyword()))) {
                matched.add(row);
            }
        }
        matched.sort((left, right) -> compare(left, right, plan));
        int limit = Math.min(matched.size(), plan.topN());
        List<ReportQaDTO.Row> rows = new ArrayList<>(limit);
        for (RawRow row : matched.subList(0, limit)) {
            List<ReportQaDTO.Value> cells = new ArrayList<>(metrics.size());
            for (ReportMetric metric : metrics) {
                cells.add(value(metric, row.values().get(metric.code())));
            }
            rows.add(ReportQaDTO.Row.builder().label(row.label()).cells(cells).build());
        }
        return rows;
    }

    private int compare(RawRow left, RawRow right, Plan plan) {
        String code = plan.sortMetric() == null ? null : plan.sortMetric().code();
        BigDecimal a = toDecimal(code == null ? null : left.values().get(code));
        BigDecimal b = toDecimal(code == null ? null : right.values().get(code));
        if (a == null || b == null) {
            return a == null ? (b == null ? 0 : 1) : -1;
        }
        return plan.ascending() ? a.compareTo(b) : b.compareTo(a);
    }

    /**
     * 答案固定是「区间 + 汇总数 + 明细首行」三段，读的人能照着这句话回报表页对数；
     * 模型没有参与这句话，所以也不存在它对不上的可能
     */
    private String answer(Plan plan, List<ReportQaDTO.Value> summary, List<ReportQaDTO.Row> rows) {
        StringBuilder text = new StringBuilder();
        text.append(plan.start()).append(" 至 ").append(plan.end()).append("，")
                .append(plan.dataset().getName()).append('。');
        if (!summary.isEmpty()) {
            List<String> parts = new ArrayList<>(summary.size());
            summary.forEach(item -> parts.add(item.getName() + " " + item.getText()));
            text.append(String.join("、", parts)).append('。');
        }
        if (plan.keyword() != null && rows.isEmpty()) {
            return text.append("按「").append(plan.keyword()).append("」没有找到匹配的记录。").toString();
        }
        if (!rows.isEmpty()) {
            ReportQaDTO.Row first = rows.get(0);
            text.append("按").append(plan.sortMetric().name()).append(plan.ascending() ? "升序" : "降序")
                    .append("取前 ").append(rows.size()).append(" 行，首行 ").append(first.getLabel())
                    .append(' ').append(leadCell(plan, first)).append('。');
        }
        return text.toString();
    }

    /** 首行只引用排序那一列的数：把明细第一列当成「答案」会让读的人以为那句是随便挑的 */
    private String leadCell(Plan plan, ReportQaDTO.Row row) {
        for (ReportQaDTO.Value cell : row.getCells()) {
            if (cell.getCode().equals(plan.sortMetric().code())) {
                return cell.getText();
            }
        }
        return row.getCells().isEmpty() ? "" : row.getCells().get(0).getText();
    }

    private ReportQaDTO.Value value(ReportMetric metric, Object raw) {
        return ReportQaDTO.Value.builder()
                .code(metric.code())
                .name(metric.name())
                .text(format(metric, raw))
                .build();
    }

    private ReportQaDTO failure(String question, AiCallResult result) {
        AiErrorCode code = result.getErrorCode() == null ? AiErrorCode.UPSTREAM_4XX : result.getErrorCode();
        return ReportQaDTO.builder()
                .question(question)
                .answer(null)
                .notes(List.of())
                .summary(List.of())
                .rows(List.of())
                .aiReason(code.name())
                .aiMessage(result.getErrorMessage())
                .aiTaskId(result.getAiTaskId())
                .build();
    }

    /**
     * 问题落在目录外时不查库，也不把「不支持」报成失败：ai_task_log 里那行仍是一次成功调用，
     * 页面要给出的是「可以问哪三张报表」，而不是让管理员去开模型
     */
    private ReportQaDTO unanswered(String question, AiCallResult result, Plan plan) {
        List<String> labels = new ArrayList<>(ReportDataset.values().length);
        for (ReportDataset dataset : ReportDataset.values()) {
            labels.add(dataset.getName());
        }
        List<String> notes = new ArrayList<>(plan.notes());
        notes.add("目前只支持按" + String.join("、", labels) + "这三张报表提问");
        return ReportQaDTO.builder()
                .question(question)
                .startDate(plan.start())
                .endDate(plan.end())
                .answer("这个问题用到的口径不在现有报表里，换个问法我再取一次。")
                .notes(notes)
                .summary(List.of())
                .rows(List.of())
                .aiReason(OUT_OF_SCOPE)
                .aiTaskId(result.getAiTaskId())
                .model(result.getModel())
                .rationale(result.getRationale())
                .generatedTime(LocalDateTime.now())
                .build();
    }

    private String format(ReportMetric metric, Object raw) {
        BigDecimal decimal = toDecimal(raw);
        if (decimal == null) {
            return "—";
        }
        boolean money = "元".equals(metric.unit());
        boolean rate = "%".equals(metric.unit()) || "分".equals(metric.unit());
        String pattern = money ? "#,##0.00" : rate ? "#,##0.#" : "#,##0";
        BigDecimal scaled = decimal.setScale(money ? 2 : rate ? 1 : 0, RoundingMode.HALF_UP);
        return new DecimalFormat(pattern).format(scaled) + metric.unit();
    }

    private BigDecimal toDecimal(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof BigDecimal decimal) {
            return decimal;
        }
        if (value instanceof Number number) {
            return new BigDecimal(number.toString());
        }
        try {
            return new BigDecimal(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private LocalDate parseDate(String raw) {
        String text = trimToNull(raw);
        if (text == null) {
            return null;
        }
        if (text.length() > 10) {
            text = text.substring(0, 10);
        }
        try {
            return LocalDate.parse(text);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private LocalDate min(LocalDate left, LocalDate right) {
        return left.isAfter(right) ? right : left;
    }

    private boolean isAscending(String raw) {
        String text = trimToNull(raw);
        return text != null && (text.regionMatches(true, 0, "asc", 0, 3) || text.contains("升"));
    }

    private <T> List<T> safe(Collection<T> source) {
        return source == null ? List.of() : List.copyOf(source);
    }

    private String trimToNull(String raw) {
        if (raw == null) {
            return null;
        }
        String text = raw.trim();
        return text.isEmpty() || "null".equals(text) ? null : text;
    }

    private record RawRow(String label, Map<String, Object> values) {
    }

    private record ReportView(Map<String, Object> summary, List<RawRow> rows) {
    }

    private record Plan(ReportDataset dataset, List<String> summaryCodes, List<String> detailCodes,
                        String keyword, ReportMetric sortMetric, boolean ascending, int topN,
                        LocalDate start, LocalDate end, List<String> notes) {
    }
}
