package com.supplychain.module.inquiry.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * 手动创建询价单请求 VO
 *
 * @author supply-chain
 * @since 2026-06-12
 */
@Data
@Schema(description = "手动创建询价单请求")
public class InquiryManualCreateVO {

    @Schema(description = "商品ID列表（与aggregateIds二选一）")
    private List<Long> productIds;

    @NotEmpty(message = "供应商ID列表不能为空")
    @Schema(description = "供应商ID列表", required = true)
    private List<Long> supplierIds;

    @NotNull(message = "截止时间不能为空")
    @Schema(description = "截止时间（格式：yyyy-MM-dd HH:mm:ss）", required = true)
    private String deadline;

    @Schema(description = "有效天数")
    private Integer validDays;

    @Schema(description = "供货要求")
    private String supplyRequirement;
}
