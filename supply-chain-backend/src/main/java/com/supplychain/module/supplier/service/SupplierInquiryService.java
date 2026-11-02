package com.supplychain.module.supplier.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.inquiry.dto.SupplierInquiryDTO;

import java.util.Map;

/**
 * 供应商询价 Service 接口
 *
 * @author supply-chain
 * @since 2026-06-25
 */
public interface SupplierInquiryService {

    /**
     * 获取询价单列表
     */
    PageResult<SupplierInquiryDTO> getList(PageParam param, String status, Long supplierId);

    /**
     * 获取询价单详情
     */
    SupplierInquiryDTO getDetail(Long id, Long supplierId);

    /**
     * 获取未读通知数
     */
    Long getUnreadCount(Long supplierId);

    /**
     * 获取统计数据
     */
    Map<String, Long> getStats(Long supplierId);
}
