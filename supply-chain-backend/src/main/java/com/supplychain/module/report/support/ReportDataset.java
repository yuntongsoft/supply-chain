package com.supplychain.module.report.support;

import lombok.Getter;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 报表问答的语义层目录：一个数据集就是报表页的一张表，dimension 是这张表的行粒度，
 * summary 与 detail 的编码分别对应统计 DTO 的 stats 字段与 records 字段。
 * 模型只能在这份目录里选，目录外没有任何取数通道，因此也不存在越权查询另一张表的路径。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Getter
public enum ReportDataset {

    /** 门店多维分析 */
    STORE("store", "门店多维分析", "门店", "amount",
            List.of(
                    new ReportMetric("activeStoreCount", "活跃门店数", "家"),
                    new ReportMetric("totalRequestCount", "要货单量", "单"),
                    new ReportMetric("totalAmount", "采购金额", "元"),
                    new ReportMetric("fulfillmentRate", "订单履约率", "%")),
            List.of(
                    new ReportMetric("requestCount", "要货单数", "单"),
                    new ReportMetric("amount", "采购金额", "元"),
                    new ReportMetric("orderCount", "采购订单数", "单"))),

    /** 采购品类分析 */
    PURCHASE("purchase", "采购品类分析", "一级品类", "amount",
            List.of(
                    new ReportMetric("totalAmount", "采购总额", "元"),
                    new ReportMetric("totalOrderCount", "订单总数", "单"),
                    new ReportMetric("categoryCount", "覆盖品类数", "类"),
                    new ReportMetric("abnormalRate", "异常单率", "%")),
            List.of(
                    new ReportMetric("amount", "采购金额", "元"),
                    new ReportMetric("orderCount", "订单数", "单"),
                    new ReportMetric("supplierCount", "供应商数", "家"))),

    /** 供应商绩效分析 */
    SUPPLIER("supplier", "供应商绩效分析", "供应商", "winRate",
            List.of(
                    new ReportMetric("activeSupplierCount", "合作供应商数", "家"),
                    new ReportMetric("newSupplierCount", "新增入驻数", "家"),
                    new ReportMetric("avgScore", "平均评分", "分"),
                    new ReportMetric("totalQuotes", "报价总数", "次"),
                    new ReportMetric("onTimeDeliveryRate", "准时交付率", "%")),
            List.of(
                    new ReportMetric("quoteCount", "报价次数", "次"),
                    new ReportMetric("winCount", "中标次数", "次"),
                    new ReportMetric("winRate", "中标率", "%"),
                    new ReportMetric("totalAmount", "成交金额", "元")));

    /** 数据集编码，同时是报表页的 reportType */
    private final String code;
    private final String name;

    /** 行粒度：一家门店、一个品类还是一家供应商 */
    private final String dimension;

    /** 提问没点明排序字段时沿用报表页自己的排序，避免同一个问题在两处给出不同第一名 */
    private final String defaultSortMetric;

    private final List<ReportMetric> summaryMetrics;
    private final List<ReportMetric> detailMetrics;

    ReportDataset(String code, String name, String dimension, String defaultSortMetric,
                  List<ReportMetric> summaryMetrics, List<ReportMetric> detailMetrics) {
        this.code = code;
        this.name = name;
        this.dimension = dimension;
        this.defaultSortMetric = defaultSortMetric;
        this.summaryMetrics = List.copyOf(summaryMetrics);
        this.detailMetrics = List.copyOf(detailMetrics);
    }

    public static ReportDataset of(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        String wanted = code.trim();
        for (ReportDataset dataset : values()) {
            if (dataset.code.equalsIgnoreCase(wanted) || dataset.name.equals(wanted)) {
                return dataset;
            }
        }
        return null;
    }

    /** 目录里的编码是唯一能被取数的编码，模型发明的都在这里被丢掉 */
    public ReportMetric metric(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        String wanted = code.trim();
        for (ReportMetric metric : summaryMetrics) {
            if (metric.code().equals(wanted)) {
                return metric;
            }
        }
        for (ReportMetric metric : detailMetrics) {
            if (metric.code().equals(wanted)) {
                return metric;
            }
        }
        return null;
    }

    public boolean isDetail(String code) {
        return code != null && detailMetrics.stream().anyMatch(metric -> metric.code().equals(code.trim()));
    }

    public List<String> summaryCodes() {
        List<String> codes = new ArrayList<>(summaryMetrics.size());
        summaryMetrics.forEach(metric -> codes.add(metric.code()));
        return codes;
    }

    public List<String> detailCodes() {
        List<String> codes = new ArrayList<>(detailMetrics.size());
        detailMetrics.forEach(metric -> codes.add(metric.code()));
        return codes;
    }

    /** 模型漏填数据集时用它反推：只有一个数据集含这些编码才敢认，含糊的宁可判成不支持 */
    public static ReportDataset containing(List<String> codes) {
        if (codes == null || codes.isEmpty()) {
            return null;
        }
        Set<ReportDataset> matched = new LinkedHashSet<>();
        for (ReportDataset dataset : values()) {
            boolean all = true;
            for (String code : codes) {
                if (dataset.metric(code) == null) {
                    all = false;
                    break;
                }
            }
            if (all) {
                matched.add(dataset);
            }
        }
        return matched.size() == 1 ? matched.iterator().next() : null;
    }
}
