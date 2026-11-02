package com.supplychain.module.store.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 门店账号保存请求 VO
 *
 * @author supply-chain
 * @since 2026-06-09
 */
@Data
@Schema(description = "门店账号保存请求")
public class StoreAccountSaveVO {

    @NotNull(message = "门店ID不能为空")
    @Schema(description = "门店ID", required = true)
    private Long storeId;

    @NotBlank(message = "账号不能为空")
    @Schema(description = "账号", required = true)
    private String username;

    @NotBlank(message = "密码不能为空")
    @Schema(description = "密码", required = true)
    private String password;

    @NotBlank(message = "联系人姓名不能为空")
    @Schema(description = "联系人姓名", required = true)
    private String contactName;

    @Schema(description = "联系电话")
    private String phone;

    @Schema(description = "备注")
    private String remark;
}
