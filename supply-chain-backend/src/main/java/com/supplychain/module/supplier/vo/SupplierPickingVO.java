package com.supplychain.module.supplier.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 供应商配货请求 VO
 *
 * @author supply-chain
 * @since 2026-06-15
 */
@Data
@Schema(description = "供应商配货请求")
public class SupplierPickingVO {

    @Schema(description = "备注")
    private String remark;
}
