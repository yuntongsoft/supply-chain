package com.supplychain.module.sales.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDateTime;

/**
 * 销售单查询参数
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@Data
@Schema(description = "销售单查询参数")
public class SaleOrderQueryVO {

    @Schema(description = "门店ID，门店端由登录态覆盖，无需传入")
    private Long storeId;

    @Schema(description = "状态：0-生效 1-已作废")
    private String status;

    @Schema(description = "来源：manual-总部代登记 store-门店登记 import-外部导入")
    private String sourceType;

    @Schema(description = "关键字，按销售单号或外部单号模糊匹配")
    private String keyword;

    @Schema(description = "销售时间起（含），格式 yyyy-MM-dd HH:mm:ss")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime startTime;

    @Schema(description = "销售时间止（含），格式 yyyy-MM-dd HH:mm:ss")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime endTime;
}
