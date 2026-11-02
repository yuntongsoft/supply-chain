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
 *
 * @author supply-chain
 * @since 2026-06-15
 */
@Data
public class QuoteItemPriceUpdateVO {

    /** 待更新的报价明细列表 */
    @NotEmpty(message = "报价明细不能为空")
    @Valid
    private List<Item> items;

    /**
     * 单条报价明细的采购价
     */
    @Data
    public static class Item {

        /** 报价明细ID */
        @NotNull(message = "报价明细ID不能为空")
        private Long quoteItemId;

        /** 采购单价（元），须大于 0 */
        @NotNull(message = "采购价不能为空")
        @DecimalMin(value = "0.01", message = "采购价必须大于0")
        private BigDecimal purchasePrice;
    }
}
