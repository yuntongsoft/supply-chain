package com.supplychain.module.system.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDateTime;

/**
 * AI 采纳效果与安全审计视图的入参：只有时间窗。
 * 指标是按环节全量分布，不跟随调用记录页的环节、端、模型筛选，
 * 否则页面上会出现「按评标筛过」实际却算了所有环节的误导。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Data
@Schema(description = "AI 采纳效果统计请求")
public class AiAdoptionMetricQueryVO {

    @Schema(description = "开始时间（格式：yyyy-MM-dd HH:mm:ss），空则由服务层按结束时间前 7 天取窗")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime startTime;

    @Schema(description = "结束时间（格式：yyyy-MM-dd HH:mm:ss），空则取当前时刻；与开始时间的跨度上限 90 天")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime endTime;
}
