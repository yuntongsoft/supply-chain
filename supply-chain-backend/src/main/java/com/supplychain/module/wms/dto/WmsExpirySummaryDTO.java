package com.supplychain.module.wms.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 临期预警汇总，按批次行计数
 *
 * @author LiuShengDong
 * @since 2026-12-13
 */
@Data
@Schema(description = "临期预警汇总")
public class WmsExpirySummaryDTO {

    @Schema(description = "已过期批次数")
    private Integer expiredCount;

    @Schema(description = "7 天内到期批次数")
    private Integer within7Count;

    @Schema(description = "预警期内批次数")
    private Integer warningCount;
}
