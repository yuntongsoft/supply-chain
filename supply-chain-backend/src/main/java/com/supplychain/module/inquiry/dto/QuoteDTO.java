package com.supplychain.module.inquiry.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 报价单DTO
 *
 * @author supply-chain
 * @since 2026-06-15
 */
@Data
public class QuoteDTO {
    /**
     * 主键ID
     */
    private Long id;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

    /**
     * 更新时间
     */
    private LocalDateTime updateTime;

    /**
     * 询价单ID（关联inquiry_order）
     */
    private Long inquiryId;

    /**
     * 供应商ID（关联supplier）
     */
    private Long supplierId;

    /**
     * 供应商名称
     */
    private String supplierName;

    /**
     * 报价总金额
     */
    private BigDecimal totalAmount;

    /**
     * 供货周期
     */
    private String supplyCycle;


    /**
     * 配送方式
     */
    private String deliveryMode;

    /**
     * 售后说明
     */
    private String afterSaleDesc;

    /**
     * 报价单状态（供应商维度）：0-待报价 1-已报价 2-平台比价中 3-已完成 4-已关闭 5-已过期
     * 注意：具体的中标/未中标状态由 quote_item.status（商品级别）管理
     */
    private String status;

    /**
     * 报价提交时间（供应商完成报价并提交的时间）
     * 区别于 createTime（记录创建时间），此字段记录实际提交报价的时刻
     */
    private LocalDateTime quoteSubmitTime;

    /**
     * 供应商历史履约评分（非数据库字段，从 supplier 表关联查询）
     */
    private BigDecimal performanceScore;


    /**
     * 报价明细列表（非数据库字段）
     */
    private List<QuoteItemDTO> items;
}
