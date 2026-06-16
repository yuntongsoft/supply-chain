package com.supplychain.module.inquiry.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.inquiry.dto.InquiryOrderDetailDTO;
import com.supplychain.module.inquiry.dto.InquiryStatisticsDTO;
import com.supplychain.module.inquiry.dto.QuoteDTO;
import com.supplychain.module.inquiry.entity.Quote;
import com.supplychain.module.inquiry.vo.QuoteItemStoreAllocationVO;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 询价单 Service 接口
 */
public interface InquiryOrderService {

    /**
     * 分页查询询价单
     */
    PageResult<InquiryOrderDetailDTO> page(PageParam param, String status, String inquiryNo, String deadlineStart, String deadlineEnd);

    /**
     * 根据ID获取询价单详情
     */
    InquiryOrderDetailDTO getById(Long id);

    /**
     * 获取询价单详情（包含明细）
     */
    InquiryOrderDetailDTO getDetailWithItems(Long id);

    /**
     * 自动创建询价（根据商品ID列表）
     */
    void autoCreateByProducts(List<Long> productIds, LocalDateTime deadline, Integer validDays, String supplyRequirement);

    /**
     * 手动创建询价（根据商品ID列表，人工指定供应商）
     */
    void manualCreateByProducts(List<Long> productIds, List<Long> supplierIds, LocalDateTime deadline, Integer validDays, String supplyRequirement);

    /**
     * 获取报价对比
     */
    List<QuoteDTO> getQuoteComparison(Long inquiryId);

    /**
     * 自动检查并处理过期的询价单
     */
    void processExpiredInquiries();

    /**
     * 手动设置询价单过期
     */
    void expireInquiry(Long id);

    /**
     * 更新询价单备注
     */
    void updateRemark(Long id, String remark);

    /**
     * 关闭询价单
     */
    void closeInquiry(Long id);

    /**
     * 获取询价单统计数据
     */
    InquiryStatisticsDTO getStatistics();

    /**
     * 选中报价（标记为已中标）
     */
    void selectQuote(Long quoteId, Long productId, Integer purchaseQuantity);

    /**
     * 取消选中报价（取消中标状态）
     */
    void cancelQuoteSelection(Long quoteId, Long productId);

    /**
     * ⭐ 更新报价明细的门店分配（评标时使用）
     */
    void updateQuoteItemStoreAllocation(QuoteItemStoreAllocationVO vo);

    /**
     * ⭐ 自动分配门店需求（按中标数量比例）
     */
    List<QuoteItemStoreAllocationVO.StoreAllocation> autoAllocateStores(Long quoteItemId);
}
