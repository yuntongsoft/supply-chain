package com.supplychain.module.system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 系统日志 DTO
 *
 * @author supply-chain
 * @since 2026-06-01
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "系统日志")
public class SysLogDTO {

    @Schema(description = "日志ID")
    private Long id;

    @Schema(description = "操作人ID")
    private Long operatorId;

    @Schema(description = "操作人姓名")
    private String operatorName;

    @Schema(description = "操作类型")
    private String operationType;

    @Schema(description = "操作内容")
    private String operationContent;

    @Schema(description = "操作模块")
    private String module;

    @Schema(description = "关联业务ID")
    private Long businessId;

    @Schema(description = "IP地址")
    private String ip;

    @Schema(description = "操作来源：admin-管理后台, store-门店小程序, supplier-供应商小程序")
    private String source;

    @Schema(description = "操作时间")
    private LocalDateTime operationTime;

    @Schema(description = "操作结果：0-成功 1-失败")
    private String result;
}
