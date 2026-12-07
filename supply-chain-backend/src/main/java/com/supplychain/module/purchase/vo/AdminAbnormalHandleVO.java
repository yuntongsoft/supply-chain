package com.supplychain.module.purchase.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 管理员处理异常 VO
 *
 * @author supply-chain
 * @since 2026-06-11
 */
@Data
@Schema(description = "管理员处理异常")
public class AdminAbnormalHandleVO {

    @NotNull(message = "处理方式不能为空")
    @Schema(description = "处理方式: 0-线上沟通 1-终止重采 2-部分退款 3-全额退款 4-赔偿处理", requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer handleMethod;

    @Schema(description = "退款金额")
    private BigDecimal refundAmount;

    @Schema(description = "赔偿金额")
    private BigDecimal compensationAmount;

    @Schema(description = "管理员备注")
    private String adminRemark;

    /** 按 AI 草稿填写备注后提交时带回，纯人工处理不传 */
    @Schema(description = "AI 草稿任务ID，用于回写采纳")
    private Long aiTaskId;
}
