package com.supplychain.module.dict.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import jakarta.validation.constraints.NotBlank;

/**
 * 字典项保存请求 VO
 *
 * @author supply-chain
 * @since 2026-05-19
 */
@Data
@Schema(description = "字典项保存请求")
public class DictItemSaveVO {

    @Schema(description = "分类编码")
    private String categoryCode;

    @NotBlank(message = "字典标签不能为空")
    @Schema(description = "字典标签", required = true)
    private String label;

    @NotBlank(message = "字典值不能为空")
    @Schema(description = "字典值", required = true)
    private String value;

    @Schema(description = "字典项编码")
    private String itemCode;

    @Schema(description = "排序")
    private Integer sortOrder;

    @Schema(description = "状态：0-启用，1-禁用")
    private String status;

    @Schema(description = "备注")
    private String remark;
}
