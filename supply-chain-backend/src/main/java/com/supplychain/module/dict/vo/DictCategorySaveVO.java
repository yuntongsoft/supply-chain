package com.supplychain.module.dict.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import jakarta.validation.constraints.NotBlank;

/**
 * 字典分类保存请求 VO
 *
 * @author supply-chain
 * @since 2026-05-19
 */
@Data
@Schema(description = "字典分类保存请求")
public class DictCategorySaveVO {

    @Schema(description = "分类编码")
    private String categoryCode;

    @NotBlank(message = "分类名称不能为空")
    @Schema(description = "分类名称", required = true)
    private String categoryName;

    @Schema(description = "描述")
    private String description;

    @Schema(description = "排序")
    private Integer sortOrder;

    @Schema(description = "状态：0-禁用，1-启用")
    private String status;
}
