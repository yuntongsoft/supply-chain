package com.supplychain.module.purchase.vo;

import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDateTime;

/**
 * 要货单查询条件 VO
 *
 * @author supply-chain
 * @since 2026-06-15
 */
@Data
public class PurchaseRequestQueryVO {

    /**
     * 门店ID
     */
    private Long storeId;

    /**
     * 关键词（要货单号）
     */
    private String keyword;

    /**
     * 单据状态
     */
    private String status;

    /**
     * 紧急程度
     */
    private String urgency;

    /**
     * 开始时间
     */
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime startTime;

    /**
     * 结束时间
     */
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime endTime;
}