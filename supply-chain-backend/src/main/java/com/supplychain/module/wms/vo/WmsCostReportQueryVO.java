package com.supplychain.module.wms.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDateTime;

/**
 * 成本报表查询参数
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@Data
@Schema(description = "库存成本报表查询参数")
public class WmsCostReportQueryVO {

    @Schema(description = "门店ID，为空表示全部门店")
    private Long storeId;

    @Schema(description = "流水时间起（含），格式 yyyy-MM-dd HH:mm:ss；为空表示不限")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime startTime;

    @Schema(description = "流水时间止（含），格式 yyyy-MM-dd HH:mm:ss；为空表示不限")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime endTime;
}
