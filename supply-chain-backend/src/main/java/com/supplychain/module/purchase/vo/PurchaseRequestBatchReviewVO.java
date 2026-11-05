package com.supplychain.module.purchase.vo;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 要货单批量审核请求
 *
 * @author supply-chain
 * @since 2026-11-05
 */
@Data
public class PurchaseRequestBatchReviewVO {

    @NotEmpty(message = "请选择要审核的要货单")
    private List<Long> ids;

    @NotNull(message = "审核结果不能为空")
    private Boolean approved;

    @Size(max = 200, message = "审核备注不能超过200个字符")
    private String remark;
}
