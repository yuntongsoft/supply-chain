package com.supplychain.module.supplier.service;

import com.supplychain.module.inquiry.dto.QuoteDTO;
import com.supplychain.module.inquiry.entity.Quote;
import com.supplychain.module.supplier.vo.SupplierQuoteSubmitVO;

/**
 * 供应商报价 Service 接口
 *
 * @author supply-chain
 * @since 2026-06-22
 */
public interface SupplierQuoteService {

    /**
     * 查看我的报价
     */
    QuoteDTO getMyQuote(Long inquiryId, Long supplierId);

    /**
     * 提交或更新报价
     */
    void submit(SupplierQuoteSubmitVO vo, Long supplierId);

    /**
     * 撤回报价（截止前自助修正，撤回后可重新提交）
     */
    void withdraw(Long inquiryId, Long supplierId);

    /**
     * 指定供应商是否可查看该报价素材文件
     *
     * @param fileId     文件 ID
     * @param supplierId 供应商 ID
     * @return true-可访问 false-无权访问
     */
    boolean canAccessMaterial(Long fileId, Long supplierId);

}
