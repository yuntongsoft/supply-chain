package com.supplychain.module.inquiry.vo;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 批量更新报价明细实际供货量请求 VO
 *
 * @author supply-chain
 * @since 2026-06-17
 */
@Data
public class QuoteItemSupplyUpdateVO {

    /** 待更新的报价明细列表 */
    @NotEmpty(message = "报价明细不能为空")
    @Valid
    private List<Item> items;

    /**
     * 单条报价明细的实际供货量
     */
    @Data
    public static class Item {

        /** 报价明细ID */
        @NotNull(message = "报价明细ID不能为空")
        private Long quoteItemId;

        /** 实际供货量，可为 0 但不能为负 */
        @NotNull(message = "实际供货量不能为空")
        @DecimalMin(value = "0", message = "实际供货量不能为负数")
        private BigDecimal actualSupplyQuantity;
    }
}
