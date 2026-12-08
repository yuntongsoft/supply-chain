package com.supplychain.module.system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * AI 调用记录的状态分布，与列表共用同一段筛选（不含 status）。
 * 只有计数：采纳率与失败率的分母要剔掉未调用模型与未处置的行，归指标 Service 的唯一口径入口。
 *
 * @author supply-chain
 * @since 2026-12-06
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "AI 调用记录状态计数")
public class AiTaskStatusCountDTO {

    @Schema(description = "待执行/生成中")
    private Integer pending;

    @Schema(description = "已生成待处置")
    private Integer generated;

    @Schema(description = "已采纳")
    private Integer adopted;

    @Schema(description = "已忽略")
    private Integer ignored;

    @Schema(description = "失败或被跳过")
    private Integer failed;

    @Schema(description = "当前筛选条件下的总数")
    private Long total;

    @Schema(description = "时间窗被服务层兜底或收敛时的说明；所选区间原样生效时为空")
    private String windowNote;
}
