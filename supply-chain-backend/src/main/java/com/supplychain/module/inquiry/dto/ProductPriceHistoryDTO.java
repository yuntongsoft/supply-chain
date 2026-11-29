package com.supplychain.module.inquiry.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 商品历史价格参考 DTO
 * 用于询价比价时展示同一商品的历史成交价信息
 *
 * @author supply-chain
 * @since 2026-06-11
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProductPriceHistoryDTO {

    private Long productId;

    private String productName;

    private String productCode;

    private String specification;

    private String unit;

    private BigDecimal lastPurchasePrice;

    private LocalDateTime lastPurchaseTime;

    private String lastSupplierName;

    /** 历史最低成交价（全历史） */
    private BigDecimal historicalLowestPrice;

    /** 历史最高成交价（全历史） */
    private BigDecimal historicalHighestPrice;

    /** 近6个月均价 */
    private BigDecimal avgPriceLastSixMonths;

    /** 近6个月最低价 */
    private BigDecimal minPriceLastSixMonths;

    /** 近6个月采购次数 */
    private Integer purchaseCountLastSixMonths;

    private Integer totalHistoryCount;

    /** 历史成交记录（分页） */
    private List<PriceRecord> history;

    /**
     * 单条历史成交记录
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PriceRecord {
        private String orderNo;
        private Long orderId;
        private String supplierName;
        private BigDecimal unitPrice;
        private BigDecimal quantity;
        private BigDecimal subtotal;
        private LocalDateTime purchaseTime;
    }
}
