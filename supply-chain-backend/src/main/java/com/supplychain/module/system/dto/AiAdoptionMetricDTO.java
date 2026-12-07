package com.supplychain.module.system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * AI 采纳效果与安全审计视图的出参。
 * 环节名与原因文案在服务端按枚举翻成中文随参带出，页面只渲染这些标签：
 * 表名、列名与枚举码一旦出现在读给管理员的那句话里，这张表就成了只有写代码的人看得懂的东西。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "AI 采纳效果与安全审计统计")
public class AiAdoptionMetricDTO {

    @Schema(description = "实际生效的统计区间起点")
    private LocalDateTime startTime;

    @Schema(description = "实际生效的统计区间终点")
    private LocalDateTime endTime;

    @Schema(description = "时间窗被兜底或收敛时的说明；所选区间原样生效时为空")
    private String windowNote;

    @Schema(description = "区间内的调用记录总行数")
    private Long totalRows;

    @Schema(description = "每个环节一行，按环节登记的顺序排列")
    private List<TaskEffect> tasks;

    @Schema(description = "失败与拦截原因分布，按条数倒序")
    private List<ReasonCount> reasons;

    @Schema(description = "原因分布被截断时的说明；未截断时为空")
    private String reasonNote;

    @Schema(description = "数据安全拦截汇总")
    private Security security;

    @Schema(description = "上游串联产生的记录执行情况")
    private Chained chained;

    @Schema(description = "调用记录保留天数")
    private Integer retentionDays;

    @Schema(description = "保留期口径说明")
    private String retentionNote;

    /**
     * 一个环节的采纳效果。三态与「不适用」分开给：
     * 没有既成事实可比的环节给一句原因而不是 0%，否则读的人以为建议没人用。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "环节采纳效果")
    public static class TaskEffect {

        @Schema(description = "环节标识，仅供列表跳转筛选，不在页面渲染")
        private String taskType;

        @Schema(description = "环节名称")
        private String taskLabel;

        @Schema(description = "生成过的草稿数（批量环节按建议行数）")
        private Long generated;

        @Schema(description = "已采纳数")
        private Long adopted;

        @Schema(description = "已忽略数")
        private Long ignored;

        @Schema(description = "已生成但还没被人处置数")
        private Long pending;

        @Schema(description = "失败或被跳过数")
        private Long failed;

        @Schema(description = "因数据不足而没有给出建议量的行数，仅批量环节有值")
        private Long insufficient;

        @Schema(description = "本行条数口径的说明；单草稿环节为空")
        private String countNote;

        @Schema(description = "该环节是否具备可比对的实际单据")
        private Boolean comparable;

        @Schema(description = "不可比时给管理员的那句原因")
        private String notApplicableReason;

        @Schema(description = "已按建议执行")
        private Integer asAdvised;

        @Schema(description = "与建议不同")
        private Integer differed;

        @Schema(description = "无可比对的实际单据，不计入分母")
        private Integer noActualRecord;

        @Schema(description = "未修改直接采纳占已处置的比例，百分数；分母为空时为 null")
        private BigDecimal adoptionRate;

        @Schema(description = "采纳后被修改的比例，百分数；无可比对样本时为 null")
        private BigDecimal modifyRate;

        @Schema(description = "「与建议不同」差在哪的一句说明")
        private String diffNote;

        @Schema(description = "样本被截断时的说明")
        private String sampleNote;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "原因分布行")
    public static class ReasonCount {

        @Schema(description = "环节标识，仅供列表跳转筛选，不在页面渲染")
        private String taskType;

        @Schema(description = "环节名称")
        private String taskLabel;

        @Schema(description = "原因标识，仅供列表跳转筛选，不在页面渲染")
        private String errorCode;

        @Schema(description = "原因文案")
        private String reasonLabel;

        @Schema(description = "条数")
        private Long count;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "安全拦截汇总")
    public static class Security {

        @Schema(description = "上送前因含个人信息或超分级被挡下的次数")
        private Long outboundBlocked;

        @Schema(description = "模型回复含敏感内容被整条丢弃的次数")
        private Long inboundBlocked;

        @Schema(description = "模型依据未通过复核、只交付结构化结果的次数")
        private Long rationaleUnverified;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "串联记录执行情况")
    public static class Chained {

        @Schema(description = "已挂上但还没跑的次数")
        private Long pending;

        @Schema(description = "已生成草稿的次数")
        private Long generated;

        @Schema(description = "已采纳的次数")
        private Long adopted;

        @Schema(description = "已忽略的次数")
        private Long ignored;

        @Schema(description = "失败或被跳过的次数")
        private Long failed;

        @Schema(description = "最早一条还没跑的时间，用于看出是否卡住")
        private LocalDateTime oldestPendingTime;

        @Schema(description = "给管理员的一句结论")
        private String note;
    }
}
