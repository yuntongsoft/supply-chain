package com.supplychain.module.report.support;

/**
 * 报表问答可用的一个指标。编码逐字取自统计 DTO 的字段名，口径与报表页同源，
 * 目录里出现字段名之外的编码时取不到数，单测会把这种漂移判成失败。
 *
 * @param code 指标编码，与 DTO 字段名一致
 * @param name 送给模型的中文名称，也是答案里的展示名
 * @param unit 单位，用于拼装答案句子
 *
 * @author supply-chain
 * @since 2026-12-07
 */
public record ReportMetric(String code, String name, String unit) {
}
