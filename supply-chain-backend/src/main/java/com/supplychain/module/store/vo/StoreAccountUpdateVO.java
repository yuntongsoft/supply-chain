package com.supplychain.module.store.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 门店账号更新请求 VO
 *
 * @author supply-chain
 * @since 2026-06-12
 */
@Data
@Schema(description = "门店账号更新请求")
public class StoreAccountUpdateVO {

    @NotNull(message = "账号ID不能为空")
    @Schema(description = "账号ID", required = true)
    private Long id;

    @NotBlank(message = "联系人姓名不能为空")
    @Schema(description = "联系人姓名", required = true)
    private String contactName;

    @Schema(description = "联系电话")
    private String phone;

    @Schema(description = "备注")
    private String remark;
}
