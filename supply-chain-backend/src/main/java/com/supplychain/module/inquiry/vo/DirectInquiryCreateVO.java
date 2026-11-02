package com.supplychain.module.inquiry.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 直接发起供应商询价请求 VO
 * 不依赖门店要货汇总，直接选择商品和供应商发起询价
 *
 * @author supply-chain
 * @since 2026-06-12
 */
@Data
@Schema(description = "直接发起供应商询价请求")
public class DirectInquiryCreateVO {

    @NotEmpty(message = "商品ID列表不能为空")
    @Schema(description = "商品ID列表", required = true)
    private List<Long> productIds;

    @NotEmpty(message = "商品要货数量不能为空")
    @Schema(description = "商品要货数量，key 为商品ID", required = true)
    private Map<Long, BigDecimal> productQuantities;

    @NotEmpty(message = "供应商ID列表不能为空")
    @Schema(description = "供应商ID列表", required = true)
    private List<Long> supplierIds;

    @NotBlank(message = "截止时间不能为空")
    @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}$", message = "截止时间格式必须为 yyyy-MM-dd HH:mm:ss")
    @Schema(description = "截止时间（格式：yyyy-MM-dd HH:mm:ss）", required = true)
    private String deadline;

    @Min(value = 1, message = "有效天数必须在 1~365 之间")
    @Max(value = 365, message = "有效天数必须在 1~365 之间")
    @Schema(description = "有效天数（1~365，缺省 7）")
    private Integer validDays;

    @Schema(description = "供货要求")
    private String supplyRequirement;
}
