package com.supplychain.module.inquiry.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * 自动创建询价单请求 VO
 *
 * @author supply-chain
 * @since 2026-06-15
 */
@Data
@Schema(description = "自动创建询价单请求")
public class InquiryAutoCreateVO {

    @Schema(description = "商品ID列表（与aggregateIds二选一）")
    private List<Long> productIds;

    @NotNull(message = "截止时间不能为空")
    @Schema(description = "截止时间（格式：yyyy-MM-dd HH:mm:ss）", required = true)
    private String deadline;

    @Schema(description = "有效天数")
    private Integer validDays;

    @Schema(description = "供货要求")
    private String supplyRequirement;


}
