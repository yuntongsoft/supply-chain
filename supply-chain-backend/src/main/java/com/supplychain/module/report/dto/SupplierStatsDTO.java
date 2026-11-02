package com.supplychain.module.report.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/**
 * 供应商统计响应 DTO
 *
 * @author supply-chain
 * @since 2026-07-10
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SupplierStatsDTO {

    /**
     * 统计汇总
     */
    private Stats stats;

    /**
     * 供应商明细列表
     */
    private List<SupplierRecord> records;

    /**
     * 统计汇总
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Stats {
        /**
         * 合作供应商数
         */
        private Long activeSupplierCount;

        /**
         * 新增入驻数
         */
        private Long newSupplierCount;

        /**
         * 平均评分
         */
        private Double avgScore;

        /**
         * 报价总数
         */
        private Long totalQuotes;

        /**
         * 准时交付率(%)
         */
        private Double onTimeDeliveryRate;
    }

    /**
     * 供应商明细记录
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SupplierRecord {
        /**
         * 供应商名称
         */
        private String name;

        /**
         * 报价次数
         */
        private Long quoteCount;

        /**
         * 中标次数
         */
        private Long winCount;

        /**
         * 中标率(%)
         */
        private Integer winRate;

        /**
         * 成交总金额
         */
        private BigDecimal totalAmount;
    }
}
