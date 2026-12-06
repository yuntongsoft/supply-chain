package com.supplychain.module.system.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDateTime;

/**
 * AI 调用记录查询入参
 *
 * @author supply-chain
 * @since 2026-12-06
 */
@Data
@Schema(description = "AI 调用记录查询请求")
public class AiTaskLogQueryVO {

    @Schema(description = "环节标识，取 AiTaskType.code")
    private String taskType;

    @Schema(description = "状态：0-待执行/生成中 1-已生成 2-已采纳 3-已忽略 4-失败或跳过")
    private Integer status;

    @Schema(description = "发起端：admin/store/supplier")
    private String endCode;

    @Schema(description = "模型 ID")
    private Long modelId;

    @Schema(description = "业务单号或业务对象 ID")
    private String keyword;

    @Schema(description = "开始时间（格式：yyyy-MM-dd HH:mm:ss），空则由服务层按结束时间前 7 天取窗")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime startTime;

    @Schema(description = "结束时间（格式：yyyy-MM-dd HH:mm:ss），空则取当前时刻；与开始时间的跨度上限 90 天")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime endTime;

    /**
     * keyword 只有在整体读得成数字时才参与 biz_id 匹配，
     * 否则 XML 会拿 'XJ2026…' 去和 bigint 比，MySQL 把它静默转成 0 而命中第一行。
     * 隐藏于文档：它是 XML 用的中间量，不是调用方能填的入参
     */
    @Schema(hidden = true)
    public Long getBizIdIfNumeric() {
        if (keyword == null || keyword.isBlank()) {
            return null;
        }
        for (int i = 0; i < keyword.length(); i++) {
            if (!Character.isDigit(keyword.charAt(i))) {
                return null;
            }
        }
        try {
            return Long.valueOf(keyword);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
