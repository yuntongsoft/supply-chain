package com.supplychain.module.report.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/**
 * 采购统计响应 DTO
 *
 * @author supply-chain
 * @since 2026-07-13
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PurchaseStatsDTO {

    /**
     * 统计汇总
     */
    private Stats stats;

    /**
     * 品类明细列表
     */
    private List<CategoryRecord> records;

    /**
     * 统计汇总
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Stats {
        /**
         * 采购总额
         */
        private BigDecimal totalAmount;

        /**
         * 订单总数
         */
        private Long totalOrderCount;

        /**
         * 覆盖品类数
         */
        private Long categoryCount;

        /**
         * 异常单率(%)
         */
        private Double abnormalRate;
    }

    /**
     * 品类明细记录
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CategoryRecord {
        /**
         * 品类名称
         */
        private String category;

        /**
         * 采购金额
         */
        private BigDecimal amount;

        /**
         * 订单数
         */
        private Integer orderCount;

        /**
         * 供应商数
         */
        private Integer supplierCount;
    }
}
