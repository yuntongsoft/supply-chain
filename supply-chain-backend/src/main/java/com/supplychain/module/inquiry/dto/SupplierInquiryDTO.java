package com.supplychain.module.inquiry.dto;

import com.supplychain.module.inquiry.entity.InquiryOrderItem;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 供应商询价单 DTO，向供应商端输出询价单摘要、商品概况与报价进度
 *
 * @author supply-chain
 * @since 2026-06-15
 */
@Data
public class SupplierInquiryDTO {
    /** 询价单ID */
    private Long id;

    /** 询价单号 */
    private String orderNo;

    /** 询价单标题 */
    private String title;

    /** 报价截止时间 */
    private LocalDateTime deadline;

    /** 截止时间展示文本，格式 yyyy-MM-dd HH:mm */
    private String deadlineText;

    /** 剩余倒计时文本，格式 HH:mm:ss，已过期时为“已截止” */
    private String countdown;

    /** 询价单状态编码 */
    private String status;

    /** 询价单状态中文文本 */
    private String statusText;

    /** 商品摘要，如“红富士苹果 等3项” */
    private String productSummary;

    /** 本次询价涉及的商品项数 */
    private Integer productCount;

    /** 要货总数量 */
    private BigDecimal totalQuantity;

    /** 该供应商本次报价总金额（元），未报价时为空 */
    private BigDecimal quotedPrice;

    /** 该供应商的报价状态编码（待报价、已报价等） */
    private String quoteStatus;

    /** 询价商品明细列表 */
    private List<InquiryOrderItem> items;

    /** 供货要求（交期、包装、验收等说明） */
    private String supplyRequirement;
    /**
     * 报价提交时间（供应商完成报价并提交的时间）
     * 区别于 createTime（记录创建时间），此字段记录实际提交报价的时刻
     */
    private LocalDateTime quoteSubmitTime;
}
