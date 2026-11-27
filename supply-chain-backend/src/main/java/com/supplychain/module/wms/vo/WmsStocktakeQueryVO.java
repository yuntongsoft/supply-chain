package com.supplychain.module.wms.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDateTime;

/**
 * 盘点单查询参数
 *
 * @author supply-chain
 * @since 2026-11-21
 */
@Data
@Schema(description = "盘点单查询参数")
public class WmsStocktakeQueryVO {

    @Schema(description = "门店ID，门店端由登录态覆盖，无需传入")
    private Long storeId;

    @Schema(description = "盘点类型：0-全盘 1-抽盘，字典 wms_stocktake_type")
    private String stocktakeType;

    @Schema(description = "状态：0-待审核 1-已生效 2-已驳回 3-已作废 4-盘点中，字典 wms_stocktake_status")
    private String status;

    @Schema(description = "关键字，按盘点单号模糊匹配")
    private String keyword;

    @Schema(description = "生效时间起（含），格式 yyyy-MM-dd HH:mm:ss；待审核单无生效时间，按创建时间兜底")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime startTime;

    @Schema(description = "生效时间止（含），格式 yyyy-MM-dd HH:mm:ss")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime endTime;
}
