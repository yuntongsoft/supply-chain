package com.supplychain.module.inquiry.vo;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 批量更新报价明细采购价请求 VO
 */
@Data
public class QuoteItemPriceUpdateVO {

    @NotEmpty(message = "报价明细不能为空")
    @Valid
    private List<Item> items;

    @Data
    public static class Item {

        @NotNull(message = "报价明细ID不能为空")
        private Long quoteItemId;

        @NotNull(message = "采购价不能为空")
        @DecimalMin(value = "0.01", message = "采购价必须大于0")
        private BigDecimal purchasePrice;
    }
}
