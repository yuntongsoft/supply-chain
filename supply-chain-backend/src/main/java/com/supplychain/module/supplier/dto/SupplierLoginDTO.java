package com.supplychain.module.supplier.dto;

import com.supplychain.module.supplier.entity.Supplier;
import com.supplychain.module.supplier.entity.SupplierAccount;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * 供应商登录响应 DTO
 *
 * @author supply-chain
 * @since 2026-06-12
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "供应商登录响应")
public class SupplierLoginDTO {

    @Schema(description = "Token")
    private String token;

    @Schema(description = "账号信息")
    private SupplierAccount account;

    @Schema(description = "供应商信息")
    private Supplier supplier;

    @Schema(description = "供应商名称")
    private String supplierName;

    @Schema(description = "等级")
    private String level;

    @Schema(description = "绩效评分")
    private BigDecimal performanceScore;

    @Schema(description = "供应商ID")
    private Long supplierId;
}
