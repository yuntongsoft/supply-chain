package com.supplychain.module.inquiry.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 一次报价响应样本的原始两列：询价单发起时间与供应商提交时间。
 * 时长与脏值过滤放在规则侧算，SQL 只负责取行，否则「≤0 与 >30 天」这类口径没法单测。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SupplierResponseSampleDTO {

    /** 同一次询价单的多条同类目明细只能算一个样本，按 (supplierId, inquiryId) 去重 */
    private Long inquiryId;

    private Long supplierId;

    private LocalDateTime inquiryCreateTime;

    private LocalDateTime submitTime;
}
