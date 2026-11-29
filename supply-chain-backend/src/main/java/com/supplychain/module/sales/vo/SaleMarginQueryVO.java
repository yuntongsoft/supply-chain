package com.supplychain.module.sales.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDateTime;

/**
 * 毛利报表查询参数：按销售/退货业务时间归期，未选时间统计全部历史
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@Data
@Schema(description = "毛利报表查询参数")
public class SaleMarginQueryVO {

    @Schema(description = "门店ID，为空表示全部门店")
    private Long storeId;

    @Schema(description = "商品编码或名称关键字")
    private String keyword;

    @Schema(description = "业务时间起（含），格式 yyyy-MM-dd HH:mm:ss")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime startTime;

    @Schema(description = "业务时间止（含），格式 yyyy-MM-dd HH:mm:ss")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime endTime;
}
