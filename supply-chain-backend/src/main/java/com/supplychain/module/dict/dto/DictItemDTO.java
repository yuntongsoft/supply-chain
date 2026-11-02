package com.supplychain.module.dict.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 字典项 DTO
 * 字段名与 SysDictItem Entity 保持一致，方便 BeanUtils.copyProperties()
 *
 * @author supply-chain
 * @since 2026-05-18
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "字典项")
public class DictItemDTO {

    @Schema(description = "字典项ID")
    private Long id;

    @Schema(description = "所属分类ID")
    private Long categoryId;

    @Schema(description = "分类编码（额外字段，需要联表查询）")
    private String categoryCode;

    @Schema(description = "字典项标签")
    private String itemLabel;

    @Schema(description = "字典项值")
    private String itemValue;

    @Schema(description = "字典项编码")
    private String itemCode;

    @Schema(description = "排序号")
    private Integer sortOrder;

    @Schema(description = "状态：0-启用 1-禁用")
    private String status;

    @Schema(description = "备注")
    private String remark;
}
