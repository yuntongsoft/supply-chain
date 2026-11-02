package com.supplychain.module.inquiry.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 调整供应商请求 VO
 *
 * @author supply-chain
 * @since 2026-06-12
 */
@Data
@Schema(description = "调整供应商请求")
public class InquirySupplierAdjustVO {

    @Schema(description = "备注")
    private String remark;
}
