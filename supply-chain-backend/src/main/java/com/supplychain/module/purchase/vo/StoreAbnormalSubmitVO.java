package com.supplychain.module.purchase.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 门店提交异常工单 VO
 *
 * @author supply-chain
 * @since 2026-06-18
 */
@Data
@Schema(description = "门店提交异常工单")
public class StoreAbnormalSubmitVO {

    @NotBlank(message = "异常类型不能为空")
    @Schema(description = "异常类型", requiredMode = Schema.RequiredMode.REQUIRED)
    private String abnormalType;

    @NotBlank(message = "异常描述不能为空")
    @Schema(description = "异常描述", requiredMode = Schema.RequiredMode.REQUIRED)
    private String description;

    @Schema(description = "证据图片(JSON数组)")
    private String evidenceImages;

    @Schema(description = "证据文件(JSON数组)")
    private String evidenceFiles;
}
