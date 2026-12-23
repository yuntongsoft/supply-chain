package com.supplychain.module.report.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.ai.AiBizType;
import com.supplychain.common.ai.AiCallRequest;
import com.supplychain.common.ai.AiCallResult;
import com.supplychain.common.ai.AiEnd;
import com.supplychain.common.ai.AiErrorCode;
import com.supplychain.common.ai.AiGateway;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.common.ai.AiTrigger;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.report.dto.PurchaseStatsDTO;
import com.supplychain.module.report.dto.WeeklyReportDTO;
import com.supplychain.module.report.service.ReportService;
import com.supplychain.module.sales.dto.SaleMarginReportDTO;
import com.supplychain.module.sales.service.SaleMarginService;
import com.supplychain.module.sales.vo.SaleMarginQueryVO;
import com.supplychain.module.wms.dto.WmsCostReportDTO;
import com.supplychain.module.wms.service.WmsInventoryService;
import com.supplychain.module.wms.vo.WmsCostReportQueryVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.OutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 周报取数与摘要：九个指标一律从现有报表接口取，环比与结论句在服务端按这批数拼，
 * 模型只收到区间化后的表述（金额不进 prompt），因此摘要说错了也不会带出没算过的数。
 * 本类不写业务表，唯一落库是 ai_task_log，所以摘要接口用 POST。
 *
 * @author LiuShengDong
 * @since 2026-12-07
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WeeklyReportSupport {

    private static final String READY = "READY";

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private static final BigDecimal WAN = new BigDecimal("10000");

    /** 环比相对变化不足这个百分比记「持平」，否则每周都会多一条没有动作含义的涨跌 */
    private static final BigDecimal FLAT_BAND = new BigDecimal("5");

    /** 「已下单」「已付款」这类通用完成态由 AiTextGuard 兜，这里只补周报自己的领域词 */
    private static final List<String> CLAIM_PHRASES = List.of("已导出", "已补货");

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MM-dd");

    private final ReportService reportService;
    private final SaleMarginService saleMarginService;
    private final WmsInventoryService wmsInventoryService;
    private final PurchaseOrderMapper purchaseOrderMapper;
    private final AiGateway aiGateway;

    /** 只取数不调用模型：AI 关闸、没有可用模型时周报照常存在 */
    public WeeklyReportDTO weekly(LocalDate anchor) {
        LocalDate today = LocalDate.now();
        LocalDate monday = weekMonday(anchor, today);
        boolean weekClosed = !monday.plusDays(6).isAfter(today);
        LocalDate weekEnd = weekClosed ? monday.plusDays(6) : today;
        LocalDate prevStart = monday.minusDays(7);
        LocalDate prevEnd = monday.minusDays(1);

        PurchaseStatsDTO.Stats purchase = reportService.getPurchaseStats(monday, weekEnd).getStats();
        PurchaseStatsDTO.Stats prevPurchase = reportService.getPurchaseStats(prevStart, prevEnd).getStats();
        SaleMarginReportDTO margin = saleMargin(monday, weekEnd);
        SaleMarginReportDTO prevMargin = saleMargin(prevStart, prevEnd);
        WmsCostReportDTO cost = costReport(monday, weekEnd);

        Long abnormal = abnormalCount(monday, weekEnd);
        Long prevAbnormal = abnormalCount(prevStart, prevEnd);

        BigDecimal stockAmount = scale(cost.getStockAmount());
        BigDecimal outboundCost = scale(cost.getOutboundCost());
        BigDecimal coverWeeks = divide(stockAmount, outboundCost, 1);

        List<WeeklyReportDTO.Metric> metrics = new ArrayList<>(9);
        metrics.add(metric("purchaseAmount", "采购金额", scale(purchase.getTotalAmount()),
                scale(prevPurchase.getTotalAmount()), "元", moneyBand(purchase.getTotalAmount()),
                "已收货采购单金额合计，与采购报表同口径", true));
        metrics.add(metric("purchaseOrders", "采购单数", BigDecimal.valueOf(purchase.getTotalOrderCount()),
                BigDecimal.valueOf(prevPurchase.getTotalOrderCount()), "单", null,
                "已收货采购单数，与采购报表同口径", true));
        metrics.add(metric("abnormalOrders", "异常采购单", BigDecimal.valueOf(abnormal),
                BigDecimal.valueOf(prevAbnormal), "单", null,
                "按承诺归期进窗的异常状态采购单数，与采购报表异常率分子同一谓词", true));
        metrics.add(metric("salesNetAmount", "销售净额", scale(margin.getNetSalesAmount()),
                scale(prevMargin.getNetSalesAmount()), "元", moneyBand(margin.getNetSalesAmount()),
                "销售金额减退货金额，按业务时间归期，与毛利报表同口径", true));
        metrics.add(metric("grossProfit", "销售毛利", scale(margin.getGrossProfit()),
                scale(prevMargin.getGrossProfit()), "元", null,
                "净销售额减净成本", true));
        metrics.add(metric("grossRate", "毛利率", scale(margin.getGrossRate()),
                scale(prevMargin.getGrossRate()), "%", rateBand(margin.getGrossRate()),
                "毛利÷净销售额，净额不大于 0 时不计算", false));
        metrics.add(metric("stockAmount", "库存成本金额", stockAmount, null, "元", moneyBand(cost.getStockAmount()),
                "查询时点全部在库库存的成本金额，台账不回溯故无上周值", false));
        metrics.add(metric("outboundCost", "本周出库成本", outboundCost, null, "元", moneyBand(cost.getOutboundCost()),
                "本区间出库流水的成本合计", false));
        metrics.add(metric("inventoryCoverWeeks", "库存可覆盖周数", coverWeeks, null, "周",
                coverBand(coverWeeks, outboundCost), "库存成本÷本周出库成本", false));

        List<String> notes = new ArrayList<>(5);
        notes.add("库存成本金额是查询时点的快照，不是该周期末的回溯值；可覆盖周数按本周出库成本折算。");
        notes.add("采购金额只统计已收货的采购单，销售与毛利按业务时间归期，均与对应报表页同一口径。");
        if (!weekClosed) {
            notes.add("所选周尚未结束，本期只统计到 " + weekEnd + "，环比按上一整周计算。");
        }
        notes.add("导出文件含下表数字与本句结论；模型摘要只在页面展示，不进文件。");

        return WeeklyReportDTO.builder()
                .weekStart(monday)
                .weekEnd(weekEnd)
                .prevStart(prevStart)
                .prevEnd(prevEnd)
                .weekClosed(weekClosed)
                .metrics(metrics)
                .overview(overview(monday, weekEnd, metrics))
                .notes(notes)
                .build();
    }

    /** 现算一次数再调用模型：摘要里的区间必须与页面刚显示的数同源，不能拿上次缓存的区间去问模型 */
    public WeeklyReportDTO summarize(LocalDate anchor) {
        return attachSummary(weekly(anchor));
    }

    private WeeklyReportDTO attachSummary(WeeklyReportDTO dto) {
        AiCallResult result = aiGateway.call(AiCallRequest.builder()
                .task(AiTaskType.WEEKLY_SUMMARY)
                .end(AiEnd.ADMIN)
                .bizType(AiBizType.REPORT)
                .triggerType(AiTrigger.CLICK.code())
                .payload(payload(dto))
                .textPhrases(CLAIM_PHRASES)
                .build());
        dto.setAiTaskId(result.getAiTaskId());
        if (!result.isSuccess()) {
            dto.setAiReason(result.getErrorCode() == null
                    ? AiErrorCode.UPSTREAM_4XX.name() : result.getErrorCode().name());
            dto.setAiMessage(result.getErrorMessage());
            return dto;
        }
        dto.setSummary(result.getText());
        dto.setAiReason(READY);
        dto.setModel(result.getModel());
        dto.setGeneratedTime(LocalDateTime.now());
        return dto;
    }

    /**
     * 只送上送登记表里那九个键：金额一律先区间化，毛利率与库存覆盖同样给区间，
     * 因此云端模型拿不到任何一期的实际金额，异常单数是唯一的具体计数
     */
    private Map<String, Object> payload(WeeklyReportDTO dto) {
        Map<String, WeeklyReportDTO.Metric> byKey = new LinkedHashMap<>();
        for (WeeklyReportDTO.Metric metric : dto.getMetrics()) {
            byKey.put(metric.getKey(), metric);
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("weekRange", dto.getWeekStart() + " 至 " + dto.getWeekEnd());
        putBand(payload, "purchaseAmountBand", byKey.get("purchaseAmount"));
        putIfPresent(payload, "purchaseTrend", trend(byKey.get("purchaseAmount")));
        putBand(payload, "salesAmountBand", byKey.get("salesNetAmount"));
        putIfPresent(payload, "salesTrend", trend(byKey.get("salesNetAmount")));
        putBand(payload, "grossMarginBand", byKey.get("grossRate"));
        putBand(payload, "inventoryAmountBand", byKey.get("stockAmount"));
        putBand(payload, "inventoryCoverBand", byKey.get("inventoryCoverWeeks"));
        WeeklyReportDTO.Metric abnormal = byKey.get("abnormalOrders");
        if (abnormal.getValue() != null) {
            payload.put("abnormalCount", abnormal.getValue());
        }
        return payload;
    }

    private void putBand(Map<String, Object> payload, String key, WeeklyReportDTO.Metric metric) {
        if (metric != null && metric.getBand() != null) {
            payload.put(key, metric.getBand());
        }
    }

    private void putIfPresent(Map<String, Object> payload, String key, String value) {
        if (value != null) {
            payload.put(key, value);
        }
    }

    /** 导出收在本类而不并进 ReportService.exportReport：那边已经注入不到这里，反向注入会成构造器循环 */
    public void export(LocalDate anchor, OutputStream outputStream) {
        WeeklyReportDTO dto = weekly(anchor);
        try (SXSSFWorkbook workbook = new SXSSFWorkbook(100)) {
            Sheet sheet = workbook.createSheet("运营周报");
            CellStyle titleStyle = titleStyle(workbook);
            CellStyle headerStyle = headerStyle(workbook);
            CellStyle dataStyle = dataStyle(workbook);

            Row titleRow = sheet.createRow(0);
            Cell titleCell = titleRow.createCell(0);
            titleCell.setCellValue("运营周报 " + dto.getWeekStart() + " ~ " + dto.getWeekEnd());
            titleCell.setCellStyle(titleStyle);
            sheet.addMergedRegion(new CellRangeAddress(0, 0, 0, 4));

            Row overviewRow = sheet.createRow(2);
            overviewRow.createCell(0).setCellValue("结论");
            Cell overviewCell = overviewRow.createCell(1);
            overviewCell.setCellValue(dto.getOverview());
            sheet.addMergedRegion(new CellRangeAddress(2, 2, 1, 4));

            Row headerRow = sheet.createRow(4);
            String[] headers = {"指标", "本期", "上期", "环比", "口径"};
            for (int i = 0; i < headers.length; i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(headers[i]);
                cell.setCellStyle(headerStyle);
            }

            int rowNum = 5;
            for (WeeklyReportDTO.Metric metric : dto.getMetrics()) {
                Row row = sheet.createRow(rowNum++);
                text(row.createCell(0), metric.getLabel(), dataStyle);
                text(row.createCell(1), display(metric.getValue(), metric.getUnit()), dataStyle);
                text(row.createCell(2), metric.getPrevious() == null ? "—" : display(metric.getPrevious(), metric.getUnit()), dataStyle);
                text(row.createCell(3), deltaText(metric), dataStyle);
                text(row.createCell(4), metric.getBasis(), dataStyle);
            }

            rowNum++;
            for (String note : dto.getNotes()) {
                sheet.createRow(rowNum++).createCell(0).setCellValue("说明：" + note);
            }

            // 固定列宽而不 autoSize：SXSSF 的 autoSize 要先 track 列，且中文口径列会被撑到读不动
            int[] widths = {16, 16, 16, 20, 48};
            for (int i = 0; i < widths.length; i++) {
                sheet.setColumnWidth(i, widths[i] * 256);
            }
            workbook.write(outputStream);
            workbook.dispose();
        } catch (Exception e) {
            log.error("导出周报失败", e);
            throw new BusinessException("EXPORT_REPORT_FAILED", "导出报表失败，请稍后重试", e);
        }
    }

    private void text(Cell cell, String value, CellStyle style) {
        cell.setCellValue(value);
        cell.setCellStyle(style);
    }

    private String display(BigDecimal value, String unit) {
        if (value == null) {
            return "—";
        }
        if ("%".equals(unit)) {
            return value.setScale(1, RoundingMode.HALF_UP).toPlainString() + "%";
        }
        if ("元".equals(unit)) {
            return value.divide(WAN, 2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() + " 万元";
        }
        return value.stripTrailingZeros().toPlainString() + " " + unit;
    }

    private String deltaText(WeeklyReportDTO.Metric metric) {
        if (metric.getDirection() == null) {
            return "—";
        }
        if (metric.getDeltaPercent() == null) {
            return trend(metric);
        }
        return trend(metric) + " " + metric.getDeltaPercent().abs().setScale(1, RoundingMode.HALF_UP).toPlainString() + "%";
    }

    private CellStyle headerStyle(Workbook wb) {
        CellStyle style = wb.createCellStyle();
        Font font = wb.createFont();
        font.setBold(true);
        font.setFontHeightInPoints((short) 12);
        style.setFont(font);
        style.setFillForegroundColor(IndexedColors.PALE_BLUE.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        border(style);
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        return style;
    }

    private CellStyle titleStyle(Workbook wb) {
        CellStyle style = wb.createCellStyle();
        Font font = wb.createFont();
        font.setBold(true);
        font.setFontHeightInPoints((short) 14);
        style.setFont(font);
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        return style;
    }

    private CellStyle dataStyle(Workbook wb) {
        CellStyle style = wb.createCellStyle();
        border(style);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        return style;
    }

    private void border(CellStyle style) {
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
    }

    private LocalDate weekMonday(LocalDate anchor, LocalDate today) {
        LocalDate monday = (anchor != null ? anchor : today.minusDays(7)).with(DayOfWeek.MONDAY);
        // 未来的周没有数可比，退到本周而不是给一张空表
        return monday.isAfter(today) ? today.with(DayOfWeek.MONDAY) : monday;
    }

    private SaleMarginReportDTO saleMargin(LocalDate start, LocalDate end) {
        SaleMarginQueryVO query = new SaleMarginQueryVO();
        query.setStartTime(start.atStartOfDay());
        query.setEndTime(end.atTime(LocalTime.MAX));
        return saleMarginService.report(query);
    }

    private WmsCostReportDTO costReport(LocalDate start, LocalDate end) {
        WmsCostReportQueryVO query = new WmsCostReportQueryVO();
        query.setStartTime(start.atStartOfDay());
        query.setEndTime(end.atTime(LocalTime.MAX));
        return wmsInventoryService.costReport(query);
    }

    private Long abnormalCount(LocalDate start, LocalDate end) {
        return purchaseOrderMapper.selectCount(new LambdaQueryWrapper<PurchaseOrder>()
                .notIn(PurchaseOrder::getStatus, StatusEnum.PurchaseOrderStatus.INACTIVE_VALUES)
                .eq(PurchaseOrder::getStatus, StatusEnum.PurchaseOrderStatus.ABNORMAL.getValue())
                .apply("COALESCE(audit_time, create_time) >= {0}", start.atStartOfDay())
                .apply("COALESCE(audit_time, create_time) <= {0}", end.atTime(LocalTime.MAX)));
    }

    private WeeklyReportDTO.Metric metric(String key, String label, BigDecimal value, BigDecimal previous,
                                          String unit, String band, String basis, boolean withTrend) {
        WeeklyReportDTO.Metric metric = WeeklyReportDTO.Metric.builder()
                .key(key)
                .label(label)
                .value(value)
                .previous(previous)
                .unit(unit)
                .band(band)
                .basis(basis)
                .build();
        if (withTrend && previous != null) {
            BigDecimal delta = percentChange(value, previous);
            metric.setDeltaPercent(delta);
            metric.setDirection(direction(delta, value, previous));
        }
        return metric;
    }

    private BigDecimal percentChange(BigDecimal value, BigDecimal previous) {
        if (value == null || previous == null || previous.signum() == 0) {
            return null;
        }
        return value.subtract(previous).multiply(HUNDRED)
                .divide(previous.abs(), 1, RoundingMode.HALF_UP);
    }

    /** 上期无发生额时百分比没有意义，只按本期是否出现记方向 */
    private String direction(BigDecimal delta, BigDecimal value, BigDecimal previous) {
        if (value == null) {
            return null;
        }
        if (delta == null) {
            return previous.signum() == 0 && value.signum() > 0 ? "UP" : "FLAT";
        }
        if (delta.abs().compareTo(FLAT_BAND) < 0) {
            return "FLAT";
        }
        return delta.signum() > 0 ? "UP" : "DOWN";
    }

    private String trend(WeeklyReportDTO.Metric metric) {
        if (metric == null || metric.getDirection() == null) {
            return null;
        }
        if (metric.getDeltaPercent() == null) {
            return "UP".equals(metric.getDirection()) ? "上升（上期无发生额）" : "持平";
        }
        return switch (metric.getDirection()) {
            case "UP" -> "上升";
            case "DOWN" -> "下降";
            default -> "持平";
        };
    }

    private String overview(LocalDate start, LocalDate end, List<WeeklyReportDTO.Metric> metrics) {
        Map<String, WeeklyReportDTO.Metric> byKey = new LinkedHashMap<>();
        for (WeeklyReportDTO.Metric metric : metrics) {
            byKey.put(metric.getKey(), metric);
        }
        StringBuilder sb = new StringBuilder();
        sb.append(DAY.format(start)).append(" 至 ").append(DAY.format(end)).append("：采购 ");
        sb.append(count(byKey.get("purchaseOrders"))).append(" 单、").append(amount(byKey.get("purchaseAmount")));
        sb.append(qualifier(byKey.get("purchaseAmount"))).append("；销售净额 ")
                .append(amount(byKey.get("salesNetAmount")));
        sb.append(qualifier(byKey.get("salesNetAmount"))).append("，毛利率 ")
                .append(rate(byKey.get("grossRate"))).append("；库存成本 ")
                .append(amount(byKey.get("stockAmount"))).append("，按本周出库节奏")
                .append(cover(byKey.get("inventoryCoverWeeks"))).append("；异常采购单 ")
                .append(count(byKey.get("abnormalOrders"))).append(" 单。");
        return sb.toString();
    }

    private String qualifier(WeeklyReportDTO.Metric metric) {
        String trend = trend(metric);
        if (trend == null) {
            return "";
        }
        return "，环比" + ("持平".equals(trend) ? "基本持平" : trend);
    }

    private String amount(WeeklyReportDTO.Metric metric) {
        BigDecimal value = metric == null ? null : metric.getValue();
        if (value == null) {
            return "本周未采集";
        }
        return value.divide(WAN, 2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() + " 万元";
    }

    private String count(WeeklyReportDTO.Metric metric) {
        BigDecimal value = metric == null ? null : metric.getValue();
        return value == null ? "未采集" : value.stripTrailingZeros().toPlainString();
    }

    private String rate(WeeklyReportDTO.Metric metric) {
        BigDecimal value = metric == null ? null : metric.getValue();
        if (value == null) {
            return "本周无有效销售";
        }
        return value.setScale(1, RoundingMode.HALF_UP).toPlainString() + "%";
    }

    private String cover(WeeklyReportDTO.Metric metric) {
        BigDecimal value = metric == null ? null : metric.getValue();
        if (value == null) {
            return "本周无出库成本，无法折算";
        }
        return "约可覆盖 " + value.stripTrailingZeros().toPlainString() + " 周";
    }

    private String moneyBand(BigDecimal value) {
        if (value == null) {
            return null;
        }
        if (value.signum() == 0) {
            return "本周无发生额";
        }
        if (value.signum() < 0) {
            return "低于零";
        }
        BigDecimal wan = value.divide(WAN, 2, RoundingMode.HALF_UP);
        if (wan.compareTo(BigDecimal.ONE) < 0) {
            return "1 万元以内";
        }
        if (wan.compareTo(BigDecimal.TEN) < 0) {
            return "1 万-10 万元";
        }
        if (wan.compareTo(new BigDecimal("50")) < 0) {
            return "10 万-50 万元";
        }
        if (wan.compareTo(new BigDecimal("100")) < 0) {
            return "50 万-100 万元";
        }
        return "100 万元以上";
    }

    private String rateBand(BigDecimal rate) {
        if (rate == null) {
            return "本周无有效销售";
        }
        if (rate.signum() < 0) {
            return "毛利为负";
        }
        if (rate.compareTo(new BigDecimal("10")) < 0) {
            return "0-10%";
        }
        if (rate.compareTo(new BigDecimal("20")) < 0) {
            return "10-20%";
        }
        if (rate.compareTo(new BigDecimal("30")) < 0) {
            return "20-30%";
        }
        return "30% 以上";
    }

    private String coverBand(BigDecimal coverWeeks, BigDecimal outboundCost) {
        if (coverWeeks == null) {
            return outboundCost != null && outboundCost.signum() == 0 ? "本周无出库" : null;
        }
        if (coverWeeks.compareTo(BigDecimal.ONE) < 0) {
            return "1 周以内";
        }
        if (coverWeeks.compareTo(new BigDecimal("2")) < 0) {
            return "1-2 周";
        }
        if (coverWeeks.compareTo(new BigDecimal("4")) < 0) {
            return "2-4 周";
        }
        if (coverWeeks.compareTo(new BigDecimal("8")) < 0) {
            return "4-8 周";
        }
        return "8 周以上";
    }

    private BigDecimal scale(BigDecimal value) {
        return value == null ? null : value.setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal divide(BigDecimal numerator, BigDecimal denominator, int scale) {
        if (numerator == null || denominator == null || denominator.signum() <= 0) {
            return null;
        }
        return numerator.divide(denominator, scale, RoundingMode.HALF_UP);
    }
}
