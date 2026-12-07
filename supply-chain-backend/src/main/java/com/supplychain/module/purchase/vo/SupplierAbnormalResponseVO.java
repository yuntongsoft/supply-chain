package com.supplychain.module.purchase.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 供应商响应异常 VO
 *
 * @author supply-chain
 * @since 2026-06-15
 */
@Data
@Schema(description = "供应商响应异常")
public class SupplierAbnormalResponseVO {

    @NotBlank(message = "回复内容不能为空")
    @Schema(description = "供应商回复", requiredMode = Schema.RequiredMode.REQUIRED)
    private String response;

    /** 按 AI 草稿回复时带回，手工填写不传；管理端代响应同样带 */
    @Schema(description = "AI 草稿任务ID，用于回写采纳")
    private Long aiTaskId;
}
