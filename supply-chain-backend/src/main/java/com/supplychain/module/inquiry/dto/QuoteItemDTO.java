package com.supplychain.module.inquiry.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 报价明细实DTO
 *
 * @author supply-chain
 * @since 2026-06-08
 */
@Data
public class QuoteItemDTO {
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
     * 报价单ID（关联quote）
     */
    private Long quoteId;

    /**
     * 询价单明细ID（关联inquiry_order_item）
     */
    private Long inquiryItemId;

    /**
     * 商品ID（关联product）
     */
    private Long productId;

    /**
     * 商品名称
     */
    private String productName;

    /**
     * 商品编码
     */
    private String productCode;

    /**
     * 规格
     */
    private String specification;

    /**
     * 单位
     */
    private String unit;

    /**
     * 报价单价
     */
    private BigDecimal unitPrice;

    /**
     * 报价数量
     */
    private BigDecimal quantity;

    /**
     * 最大供货数量（供应商填写的最大可供应数量）
     */
    private BigDecimal maxSupplyQuantity;

    /**
     * 实际采购数量
     */
    private BigDecimal purchaseQuantity;

    /**
     * 采购单价（中标后总部核定的采购单价）
     */
    private BigDecimal purchasePrice;

    /**
     * 实际供货数量
     */
    private BigDecimal actualSupplyQuantity;

    /**
     * 报价小计
     */
    private BigDecimal subtotal;


    /**
     * 质保方案
     */
    private String warranty;

    /** 商品图片 ID 列表 */
    private List<Long> productImage;


    /** 商品视频 ID 列表 */
    private List<Long> productVideo;
    /**
     * 备注
     */
    private String remark;

    /**
     * 报价状态（商品级别）：0-待评标 1-已中标 2-未中标
     */
    private String status;

    /**
     * 门店分配信息（JSON格式）
     * 存储评标时确定的该供应商对各门店的供应数量
     * 示例: [{"storeId":1,"storeName":"门店A","quantity":30},{"storeId":2,"storeName":"门店B","quantity":50}]
     */
    private String storeAllocations;
}
