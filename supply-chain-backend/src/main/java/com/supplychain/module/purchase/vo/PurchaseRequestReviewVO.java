package com.supplychain.module.purchase.vo;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 要货单审核请求
 *
 * @author supply-chain
 * @since 2026-11-05
 */
@Data
public class PurchaseRequestReviewVO {

    @NotNull(message = "要货单ID不能为空")
    private Long id;

    @NotNull(message = "审核结果不能为空")
    private Boolean approved;

    @Size(max = 200, message = "审核备注不能超过200个字符")
    private String remark;
}
