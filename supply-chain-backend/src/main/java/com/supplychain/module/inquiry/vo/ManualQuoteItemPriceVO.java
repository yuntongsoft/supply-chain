package com.supplychain.module.inquiry.vo;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 采购员设定采购价与实际供货量请求 VO
 */
@Data
public class ManualQuoteItemPriceVO {

    @NotNull(message = "询价单ID不能为空")
    private Long inquiryId;

    @NotNull(message = "供应商ID不能为空")
    private Long supplierId;

    @NotNull(message = "商品ID不能为空")
    private Long productId;

    @NotNull(message = "采购单价不能为空")
    @DecimalMin(value = "0.01", message = "采购单价必须大于0")
    private BigDecimal unitPrice;

    @NotNull(message = "实际供货量不能为空")
    @DecimalMin(value = "0", message = "实际供货量不能为负数")
    private BigDecimal actualSupplyQuantity;
}
