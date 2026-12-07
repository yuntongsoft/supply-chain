package com.supplychain.module.report.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 周报出参。九行指标全部由现有报表接口原样算出，环比与结论文句在服务端拼；
 * 模型只拿到区间化后的表述，因此文件与页面里的数字都能在报表页复现。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WeeklyReportDTO {

    /** 实际统计的周起始日（周一） */
    private LocalDate weekStart;

    /** 实际统计的周结束日（周日），未走完的一周收敛到今天 */
    private LocalDate weekEnd;

    /** 环比基准周的起始日 */
    private LocalDate prevStart;

    private LocalDate prevEnd;

    /** false 表示这一周还没过完，统计只到今天 */
    private Boolean weekClosed;

    private List<Metric> metrics;

    /** 服务端按同一批数字拼的结论句，AI 关闸时页面靠它 */
    private String overview;

    /** 口径说明：库存快照、截断周、导出不含摘要等固定句子 */
    private List<String> notes;

    /** 模型摘要，只在页面展示，不进导出文件 */
    private String summary;

    /** READY-已生成，其余是 AiErrorCode 名 */
    private String aiReason;

    private String aiMessage;

    private Long aiTaskId;

    private String model;

    private LocalDateTime generatedTime;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Metric {
        private String key;
        private String label;
        /** 本期值，取不到为 null */
        private BigDecimal value;
        /** 上期值，库存类快照指标为 null */
        private BigDecimal previous;
        /** 环比百分数，上期为 0 或缺失时为 null */
        private BigDecimal deltaPercent;
        /** UP / DOWN / FLAT，无可比基准时为 null */
        private String direction;
        private String unit;
        /** 区间化表述，即上送给模型的那一段文字 */
        private String band;
        /** 这一行的统计口径，页面折叠区与导出都用它 */
        private String basis;
    }
}
