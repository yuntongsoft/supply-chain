package com.supplychain.module.report.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 报表问答出参。数字全部来自现有三个统计接口，answer 句子由服务端按这些数字拼，
 * 模型只提供「查哪张报表、取哪些指标、什么区间」的描述，因此答案里的数一定能在报表页复现。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReportQaDTO {

    /** 提问原文，回显用 */
    private String question;

    /** store / purchase / supplier，落在目录外时为空 */
    private String dataset;

    private String datasetLabel;

    /** 行粒度：门店、一级品类还是供应商 */
    private String dimension;

    /** 实际生效的统计区间，与报表页同一口径 */
    private LocalDate startDate;

    private LocalDate endDate;

    /** 按名称过滤用的词，未过滤为空 */
    private String keyword;

    /** 汇总指标 */
    private List<Value> summary;

    /** 明细行，按排序指标收敛到前 N 行 */
    private List<Row> rows;

    /** 明细的排序依据与方向，读的人据此判断这张表为什么是这几行 */
    private String sortMetricLabel;

    private String sortOrderLabel;

    /** 服务端拼装的答案正文 */
    private String answer;

    /** 收敛说明：跨度截断、忽略掉的目录外指标等固定句子 */
    private List<String> notes;

    /** READY-已取数，OUT_OF_SCOPE-问题落在目录外，其余是 AiErrorCode 名 */
    private String aiReason;

    private String aiMessage;

    private Long aiTaskId;

    private String model;

    /** 模型对本次取数口径的说明，已过交付判据；仅管理端下发 */
    private String rationale;

    private LocalDateTime generatedTime;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Value {
        private String code;
        private String name;
        /** 带单位与千分位的展示值，取不到数时为「—」 */
        private String text;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Row {
        /** 行名称：门店名、品类名或供应商名 */
        private String label;
        private List<Value> cells;
    }
}
