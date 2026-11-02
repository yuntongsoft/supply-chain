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

}
