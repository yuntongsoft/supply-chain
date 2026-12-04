package com.supplychain.module.inquiry.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.inquiry.dto.InquiryOrderDetailDTO;
import com.supplychain.module.inquiry.dto.InquiryStatisticsDTO;
import com.supplychain.module.inquiry.dto.ProductPriceHistoryDTO;
import com.supplychain.module.inquiry.dto.QuoteComparisonReportDTO;
import com.supplychain.module.inquiry.dto.QuoteDTO;
import com.supplychain.module.inquiry.entity.Quote;
import com.supplychain.module.inquiry.vo.QuoteItemStoreAllocationVO;
import com.supplychain.module.purchase.entity.DemandAggregateItem;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 询价单 Service 接口
 *
 * @author supply-chain
 * @since 2026-06-22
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
     * 进入评标状态，已报价的询价单在开始查看/处理报价时显式调用
     */
    void startEvaluation(Long inquiryId);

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
     *
     * @param aiTaskId 按 AI 评标草稿定标时带上，用于回写采纳；纯人工定标传 null
     */
    void selectQuote(Long quoteId, Long productId, Integer purchaseQuantity, Long aiTaskId);

    /**
     * 取消选中报价（取消中标状态）
     */
    void cancelQuoteSelection(Long quoteId, Long productId);

    /**
     * 更新报价明细的门店分配（评标时使用）
     */
    void updateQuoteItemStoreAllocation(QuoteItemStoreAllocationVO vo);

    /**
     * 自动分配门店需求（按中标数量比例）
     */
    List<QuoteItemStoreAllocationVO.StoreAllocation> autoAllocateStores(Long quoteItemId);

    /**
     * 直接发起供应商询价（不依赖门店要货汇总）
     */
    void directCreate(List<Long> productIds, Map<Long, BigDecimal> productQuantities,
                      List<Long> supplierIds, LocalDateTime deadline,
                      Integer validDays, String supplyRequirement);

    /**
     * 查询商品要货汇总明细（用于评标时按门店分配数量）
     */
    List<DemandAggregateItem> getDemandItemsForAllocation(Long quoteItemId, String startDate, String endDate);

    /**
     * 更新报价明细的采购单价
     */
    void updateQuoteItemPurchasePrice(Long quoteItemId, BigDecimal purchasePrice);

    /**
     * 更新报价明细的实际供货数量
     */
    void updateQuoteItemActualSupplyQuantity(Long quoteItemId, BigDecimal actualSupplyQuantity);

    /** 批量更新报价明细采购价，整批事务 */
    void updateQuoteItemPurchasePrices(Map<Long, BigDecimal> purchasePrices);

    /** 批量更新报价明细实际供货量，整批事务 */
    void updateQuoteItemActualSupplyQuantities(Map<Long, BigDecimal> quantities);

    /**
     * 采购员设定采购价和实际供货量（供应商未报价时也可直接设定）
     */
    void manualSetQuoteItemPrice(Long inquiryId, Long supplierId, Long productId,
                                 BigDecimal unitPrice, BigDecimal actualSupplyQuantity);

    /**
     * 多维比价报告
     */
    QuoteComparisonReportDTO getQuoteComparisonReport(Long inquiryId);

    /**
     * 商品历史价格参考
     */
    ProductPriceHistoryDTO getProductPriceHistory(Long productId, int page, int size);
}
