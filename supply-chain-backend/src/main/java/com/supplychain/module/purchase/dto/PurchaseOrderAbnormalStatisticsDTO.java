package com.supplychain.module.purchase.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 采购单异常统计 DTO
 *
 * @author supply-chain
 * @since 2026-06-16
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PurchaseOrderAbnormalStatisticsDTO {

    /**
     * 异常总数
     */
    private Long total;

    /**
     * 待处理数量
     */
    private Long pending;

    /**
     * 处理中数量
     */
    private Long processing;

    /**
     * 已解决数量
     */
    private Long resolved;

    /**
     * 已关闭数量
     */
    private Long closed;

    /**
     * 已升级数量
     */
    private Long escalated;

    /**
     * 今日新增数量
     */
    private Long todayNew;
}