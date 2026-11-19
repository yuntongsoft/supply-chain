package com.supplychain.module.wms.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDateTime;

/**
 * 出库单查询参数
 *
 * @author supply-chain
 * @since 2026-11-19
 */
@Data
@Schema(description = "出库单查询参数")
public class WmsOutboundQueryVO {

    @Schema(description = "门店ID，门店端由登录态覆盖，无需传入")
    private Long storeId;

    @Schema(description = "出库类型：1-采购退货 3-其他出库 4-报损出库 5-领用出库，字典 wms_outbound_type")
    private String outboundType;

    @Schema(description = "状态：0-待审核 1-已出库 2-已驳回 3-已作废，字典 wms_outbound_status")
    private String status;

    @Schema(description = "关键字，按出库单号、来源单号或商品名称模糊匹配")
    private String keyword;

    @Schema(description = "出库时间起（含），格式 yyyy-MM-dd HH:mm:ss；待审核单无出库时间，按创建时间兜底")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime startTime;

    @Schema(description = "出库时间止（含），格式 yyyy-MM-dd HH:mm:ss")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime endTime;
}
