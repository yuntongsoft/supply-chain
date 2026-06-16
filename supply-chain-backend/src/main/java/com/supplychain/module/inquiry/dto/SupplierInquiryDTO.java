package com.supplychain.module.inquiry.dto;

import com.supplychain.module.inquiry.entity.InquiryOrderItem;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Data
public class SupplierInquiryDTO {
    private Long id;
    private String orderNo;
    private String title;
    private LocalDateTime deadline;
    private String deadlineText;
    private String countdown;
    private String status;
    private String statusText;
    private String productSummary;
    private Integer productCount;
    private BigDecimal totalQuantity;
    private BigDecimal quotedPrice;
    private String quoteStatus;
    private List<InquiryOrderItem> items;
    private String supplyRequirement;
    /**
     * ⭐ 报价提交时间（供应商完成报价并提交的时间）
     * 区别于 createTime（记录创建时间），此字段记录实际提交报价的时刻
     */
    private LocalDateTime quoteSubmitTime;
}
