package com.supplychain.module.wms.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDateTime;

/**
 * 入库单查询参数
 *
 * @author supply-chain
 * @since 2026-11-18
 */
@Data
@Schema(description = "入库单查询参数")
public class WmsInboundQueryVO {

    @Schema(description = "门店ID，门店端由登录态覆盖，无需传入")
    private Long storeId;

    @Schema(description = "入库类型：1-采购入库 5-期初入库 等，字典 wms_inbound_type")
    private String inboundType;

    @Schema(description = "状态：2-已入库 3-已作废，字典 wms_inbound_status")
    private String status;

    @Schema(description = "关键字，按入库单号或来源单号模糊匹配")
    private String keyword;

    @Schema(description = "入库时间起（含），格式 yyyy-MM-dd HH:mm:ss")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime startTime;

    @Schema(description = "入库时间止（含），格式 yyyy-MM-dd HH:mm:ss")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime endTime;
}
