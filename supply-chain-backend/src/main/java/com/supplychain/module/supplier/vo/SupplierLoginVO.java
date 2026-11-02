package com.supplychain.module.supplier.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import jakarta.validation.constraints.NotBlank;

/**
 * 供应商登录请求 VO
 *
 * @author supply-chain
 * @since 2026-06-23
 */
@Data
@Schema(description = "供应商登录请求")
public class SupplierLoginVO {

    @NotBlank(message = "账号不能为空")
    @Schema(description = "账号", required = true)
    private String username;

    @NotBlank(message = "密码不能为空")
    @Schema(description = "密码", required = true)
    private String password;
}
