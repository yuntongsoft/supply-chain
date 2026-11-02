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

    /** 商品ID */
    private Long productId;

    /** 商品名称 */
    private String productName;

    /** 商品编码 */
    private String productCode;

    /** 规格型号 */
    private String specification;

    /** 计量单位 */
    private String unit;

    /** 上次采购价 */
    private BigDecimal lastPurchasePrice;

    /** 上次采购时间 */
    private LocalDateTime lastPurchaseTime;

    /** 上次采购供应商名称 */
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

    /** 历史总成交次数 */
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
        /** 采购单号 */
        private String orderNo;
        /** 采购单ID */
        private Long orderId;
        /** 供应商名称 */
        private String supplierName;
        /** 采购单价 */
        private BigDecimal unitPrice;
        /** 采购数量 */
        private BigDecimal quantity;
        /** 采购小计金额 */
        private BigDecimal subtotal;
        /** 采购时间 */
        private LocalDateTime purchaseTime;
    }
}
