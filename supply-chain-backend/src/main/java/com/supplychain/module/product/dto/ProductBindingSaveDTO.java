package com.supplychain.module.product.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 商品供应商绑定保存请求
 *
 * @author supply-chain
 * @since 2026-11-05
 */
@Data
public class ProductBindingSaveDTO {

    @NotNull(message = "商品ID不能为空")
    private Long productId;

    @NotEmpty(message = "绑定列表不能为空")
    @Valid
    private List<BindingItem> bindings;

    @Data
    public static class BindingItem {

        @NotNull(message = "供应商ID不能为空")
        private Long supplierId;

        @NotBlank(message = "供应商类型不能为空")
        private String supplierType;

        private BigDecimal supplyPrice;

        private Integer supplyCycle;

        private String remark;
    }
}
