package com.supplychain.module.report.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/**
 * 门店统计响应 DTO
 *
 * @author supply-chain
 * @since 2026-07-13
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StoreStatsDTO {

    /**
     * 统计汇总
     */
    private Stats stats;

    /**
     * 门店明细列表
     */
    private List<StoreRecord> records;

    /**
     * 统计汇总
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Stats {
        /**
         * 活跃门店数
         */
        private Long activeStoreCount;

        /**
         * 要货总量
         */
        private Long totalRequestCount;

        /**
         * 采购总额
         */
        private BigDecimal totalAmount;

        /**
         * 订单履约率(%)
         */
        private Double fulfillmentRate;
    }

    /**
     * 门店明细记录
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class StoreRecord {
        /**
         * 门店名称
         */
        private String name;

        /**
         * 要货数量
         */
        private Long requestCount;

        /**
         * 采购金额
         */
        private BigDecimal amount;

        /**
         * 订单总数
         */
        private Integer orderCount;
    }
}
