package com.supplychain.module.wms.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDateTime;

/**
 * 调拨单查询参数
 *
 * @author supply-chain
 * @since 2026-11-23
 */
@Data
@Schema(description = "调拨单查询参数")
public class WmsTransferQueryVO {

    @Schema(description = "调出门店ID")
    private Long fromStoreId;

    @Schema(description = "调入门店ID")
    private Long toStoreId;

    @Schema(description = "调拨类型：0-门店配送 2-调拨出库，字典 wms_transfer_type")
    private String transferType;

    @Schema(description = "状态：0-待审核 1-待收货 2-已完成 3-已驳回 4-已作废，字典 wms_transfer_status")
    private String status;

    @Schema(description = "关键字，按调拨单号模糊匹配")
    private String keyword;

    @Schema(description = "审核时间起（含），格式 yyyy-MM-dd HH:mm:ss；待审核单无审核时间，按创建时间兜底")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime startTime;

    @Schema(description = "审核时间止（含），格式 yyyy-MM-dd HH:mm:ss")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime endTime;
}
