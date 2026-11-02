package com.supplychain.module.system.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDateTime;

/**
 * 日志查询请求 VO
 *
 * @author supply-chain
 * @since 2026-06-03
 */
@Data
@Schema(description = "日志查询请求")
public class SysLogQueryVO {

    @Schema(description = "操作来源（admin-管理后台, store-门店小程序, supplier-供应商小程序）")
    private String source;

    @Schema(description = "模块名称")
    private String module;

    @Schema(description = "操作人")
    private String operator;

    @Schema(description = "操作类型")
    private String operationType;

    @Schema(description = "开始时间（格式：yyyy-MM-dd HH:mm:ss）")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime startTime;

    @Schema(description = "结束时间（格式：yyyy-MM-dd HH:mm:ss）")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime endTime;
}
