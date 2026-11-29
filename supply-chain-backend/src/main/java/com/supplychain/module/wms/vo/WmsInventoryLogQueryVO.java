package com.supplychain.module.wms.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDateTime;

/**
 * 库存流水查询参数
 *
 * @author supply-chain
 * @since 2026-11-18
 */
@Data
@Schema(description = "库存流水查询参数")
public class WmsInventoryLogQueryVO {

    @Schema(description = "门店ID，门店端由登录态覆盖，无需传入")
    private Long storeId;

    @Schema(description = "商品ID，从库存行追变动时按单商品过滤")
    private Long productId;

    @Schema(description = "变动类型：1-6、14、16 为入库方向、7-13、15 为出库方向，字典 wms_change_type")
    private String changeType;

    @Schema(description = "操作时间起（含），格式 yyyy-MM-dd HH:mm:ss")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime startTime;

    @Schema(description = "操作时间止（含），格式 yyyy-MM-dd HH:mm:ss")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime endTime;
}
