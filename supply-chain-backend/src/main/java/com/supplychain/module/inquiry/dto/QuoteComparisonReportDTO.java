package com.supplychain.module.inquiry.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/**
 * 多维比价报告 DTO
 * 聚合同一询价单下所有供应商的报价，并附带供应商历史数据、价格异常标记、综合评分
 *
 * @author supply-chain
 * @since 2026-06-12
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class QuoteComparisonReportDTO {

    private Long inquiryId;

    private String inquiryNo;

    private Integer supplierCount;

    /** 价格异常告警摘要（偏差超阈值的汇总描述） */
    private List<String> abnormalWarnings;

    /** 各供应商比价行（一行一个供应商） */
    private List<SupplierQuoteRow> supplierRows;

    /** 商品横向比价矩阵（一行一个商品，列为各供应商报价） */
    private List<ProductCompareMatrix> productMatrix;

    // 内部类

    /**
     * 供应商报价汇总行
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SupplierQuoteRow {
        private Long quoteId;
        private Long supplierId;
        private String supplierName;
        /** 供应商等级（A/B/C 等） */
        private String supplierLevel;
        /** 履约评分（0-5） */
        private BigDecimal performanceScore;
        /** 历史中标率（0-100） */
        private BigDecimal winRate;
        private Integer winCount;
        private BigDecimal totalAmount;
        private String supplyCycle;
        private String deliveryMode;
        private String afterSaleDesc;
        private String status;
        /**
         * 综合评分（系统计算）
         * 算法：价格得分50% + 履约评分30% + 交期得分20%
         * 分值越高越优
         */
        private BigDecimal comprehensiveScore;
        /**
         * 与均价偏差百分比（正数=高于均价，负数=低于均价）
         * 计算：(本供应商总报价 - 均值) / 均值 * 100
         */
        private BigDecimal priceDeviationPct;
        /** 是否价格异常（偏差绝对值 > 20%） */
        private Boolean priceAbnormal;
        /** 报价是否有效（总金额 > 0），无效报价强制置底 */
        private Boolean quoteValid;
        /** 异常说明（无效报价等需人工核实的场景） */
        private String abnormalRemark;
        /** 综合评分排名（1=最优） */
        private Integer rank;
        private List<ProductQuoteRow> productRows;
    }

    /**
     * 单个商品在某供应商的报价行
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ProductQuoteRow {
        private Long productId;
        private String productName;
        private String specification;
        private String unit;
        private BigDecimal unitPrice;
        private BigDecimal quantity;
        private BigDecimal subtotal;
        private BigDecimal maxSupplyQuantity;
        private BigDecimal actualSupplyQuantity;
        private BigDecimal avgPrice;
        private BigDecimal minPrice;
        private BigDecimal maxPrice;
        private BigDecimal deviationPct;
        private Boolean isLowestPrice;
        /** 报价单价是否异常（≤0） */
        private Boolean priceAbnormal;
        /** 异常说明（无效报价等需人工核实的场景） */
        private String abnormalRemark;
        /** 历史最低采购价（近12个月） */
        private BigDecimal historicalLowestPrice;
        private BigDecimal lastPurchasePrice;
        /** 近6个月均价 */
        private BigDecimal avgPriceLastSixMonths;
    }

    /**
     * 商品横向比价矩阵行（一个商品，各供应商报价对比）
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ProductCompareMatrix {
        private Long productId;
        private String productName;
        private String specification;
        private String unit;
        private BigDecimal avgPrice;
        private BigDecimal minPrice;
        private BigDecimal maxPrice;
        private BigDecimal historicalLowestPrice;
        private BigDecimal lastPurchasePrice;
        /** 近6月均价 */
        private BigDecimal avgPriceLastSixMonths;
        private List<SupplierPriceCell> supplierPrices;
    }

    /**
     * 矩阵中一个供应商的价格单元格
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SupplierPriceCell {
        private Long supplierId;
        private String supplierName;
        private BigDecimal unitPrice;
        private Boolean isLowestPrice;
        private Boolean priceAbnormal;
        /** 异常说明（无效报价等需人工核实的场景） */
        private String abnormalRemark;
    }
}
