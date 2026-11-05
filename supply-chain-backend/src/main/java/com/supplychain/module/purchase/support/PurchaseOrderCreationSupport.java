package com.supplychain.module.purchase.support;

import cn.hutool.core.util.IdUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.LoginUserUtil;
import com.supplychain.module.inquiry.dto.QuoteDTO;
import com.supplychain.module.inquiry.dto.QuoteItemDTO;
import com.supplychain.module.inquiry.entity.InquiryOrder;
import com.supplychain.module.inquiry.entity.InquiryOrderItem;
import com.supplychain.module.inquiry.entity.Quote;
import com.supplychain.module.inquiry.entity.QuoteItem;
import com.supplychain.module.inquiry.mapper.InquiryOrderItemMapper;
import com.supplychain.module.inquiry.mapper.InquiryOrderMapper;
import com.supplychain.module.inquiry.mapper.QuoteItemMapper;
import com.supplychain.module.inquiry.mapper.QuoteMapper;
import com.supplychain.module.inquiry.service.InquiryOrderService;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderFulfillment;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.purchase.entity.PurchaseRequest;
import com.supplychain.module.purchase.entity.PurchaseRequestItem;
import com.supplychain.module.purchase.mapper.PurchaseOrderFulfillmentMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.purchase.mapper.PurchaseRequestItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseRequestMapper;
import com.supplychain.module.purchase.vo.PurchasePriceUpdateItem;
import com.supplychain.module.system.entity.SysUser;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 采购单创建公共支撑：择优选标建单与各创建链路共用的辅助能力
 *
 * @author supply-chain
 * @since 2026-11-05
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PurchaseOrderCreationSupport {

    /**
     * 采购单 Mapper
     */
    private final PurchaseOrderMapper purchaseOrderMapper;
    /**
     * 采购单明细 Mapper
     */
    private final PurchaseOrderItemMapper purchaseOrderItemMapper;
    /**
     * 采购单履约记录 Mapper
     */
    private final PurchaseOrderFulfillmentMapper fulfillmentMapper;
    /**
     * 报价单 Mapper
     */
    private final QuoteMapper quoteMapper;
    /**
     * 报价明细 Mapper
     */
    private final QuoteItemMapper quoteItemMapper;
    /**
     * 询价单 Mapper
     */
    private final InquiryOrderMapper inquiryOrderMapper;
    /**
     * 询价单明细 Mapper
     */
    private final InquiryOrderItemMapper inquiryOrderItemMapper;
    /**
     * 要货单 Mapper
     */
    private final PurchaseRequestMapper purchaseRequestMapper;
    /**
     * 要货单明细 Mapper
     */
    private final PurchaseRequestItemMapper purchaseRequestItemMapper;
    /**
     * 询价单服务，下单前同步采购价
     */
    private final InquiryOrderService inquiryOrderService;

    /**
     * 按选中的报价明细下单：依次完成参数校验、数据准备、创建采购单与明细、
     * 生成履约记录并回写询价单和报价单状态
     *
     * @param quoteItemIds 选中的报价明细 ID 列表
     */
    public void createFromQuotes(List<Long> quoteItemIds) {
        log.info("[采购单创建-择优下单] 开始处理，选中的报价明细IDs: {}", quoteItemIds);

        try {
            // 参数校验
            validateQuoteItems(quoteItemIds);

            // 数据准备
            QuoteData quoteData = prepareQuoteData(quoteItemIds);

            // 创建采购单
            PurchaseOrder purchaseOrder = createPurchaseOrder(quoteData);

            // 创建采购明细
            createPurchaseOrderItems(purchaseOrder, quoteData);

            // 创建履约记录
            createFulfillmentRecord(purchaseOrder.getId());

            // 更新相关状态
            updateRelatedStatus(quoteData);

            log.info("[采购单创建-择优下单] 成功创建采购单，订单号: {}, 供应商: {}",
                    purchaseOrder.getOrderNo(), quoteData.getQuote().getSupplierName());
        } catch (BusinessException e) {
            log.error("[采购单创建-择优下单] 业务异常: {}", e.getMessage());
            throw e;
        } catch (Exception e) {
            log.error("[采购单创建-择优下单] 系统异常: {}", e.getMessage(), e);
            throw new BusinessException("CREATE_PURCHASE_ORDER_FAILED", "创建采购单失败，请稍后重试", e);
        }
    }

    /**
     * 校验询价单是否存在
     */
    public InquiryOrder validateInquiryExists(Long inquiryId) {
        InquiryOrder inquiry = inquiryOrderMapper.selectById(inquiryId);
        if (inquiry == null) {
            throw new BusinessException("INQUIRY_NOT_FOUND", "询价单不存在");
        }
        return inquiry;
    }

    /**
     * 校验报价明细参数
     */
    private void validateQuoteItems(List<Long> quoteItemIds) {
        if (quoteItemIds == null || quoteItemIds.isEmpty()) {
            throw new BusinessException("QUOTE_ITEMS_EMPTY", "请选择至少一个报价明细");
        }
    }

    /**
     * 准备报价数据
     */
    private QuoteData prepareQuoteData(List<Long> quoteItemIds) {
        List<QuoteItem> selectedItems = quoteItemMapper.selectBatchIds(quoteItemIds);
        if (selectedItems.isEmpty()) {
            throw new BusinessException("QUOTE_ITEMS_NOT_FOUND", "报价明细不存在");
        }

        QuoteItem firstItem = selectedItems.get(0);
        Quote quote = quoteMapper.selectById(firstItem.getQuoteId());
        if (quote == null) {
            throw new BusinessException("QUOTE_NOT_FOUND", "报价单不存在");
        }

        InquiryOrder inquiry = inquiryOrderMapper.selectById(quote.getInquiryId());
        if (inquiry == null) {
            throw new BusinessException("INQUIRY_NOT_FOUND", "询价单不存在");
        }

        List<InquiryOrderItem> inquiryItems = inquiryOrderItemMapper.selectList(
                new LambdaQueryWrapper<InquiryOrderItem>()
                        .eq(InquiryOrderItem::getInquiryId, inquiry.getId()));

        BigDecimal totalAmount = selectedItems.stream()
                .map(qi -> qi.getSubtotal() != null ? qi.getSubtotal() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return new QuoteData(selectedItems, quote, inquiry, inquiryItems, totalAmount);
    }

    /**
     * 创建采购单
     */
    private PurchaseOrder createPurchaseOrder(QuoteData quoteData) {
        PurchaseOrder purchaseOrder = new PurchaseOrder();
        purchaseOrder.setOrderNo("PO" + IdUtil.fastSimpleUUID().substring(0, 16).toUpperCase());
        purchaseOrder.setInquiryId(quoteData.getInquiry().getId());
        purchaseOrder.setQuoteId(quoteData.getQuote().getId());
        purchaseOrder.setSupplierId(quoteData.getQuote().getSupplierId());
        purchaseOrder.setSupplierName(quoteData.getQuote().getSupplierName());
        purchaseOrder.setTotalAmount(quoteData.getTotalAmount());
        purchaseOrder.setStatus(StatusEnum.PurchaseOrderStatus.PENDING_DELIVERY.getValue());
        // 当前业务仅支持直配
        purchaseOrder.setDeliveryMode(0);
        purchaseOrder.setCrossDock(0);
        purchaseOrderMapper.insert(purchaseOrder);
        log.info("[采购单创建] 已创建采购单: {}, 供应商: {}", purchaseOrder.getOrderNo(), quoteData.getQuote().getSupplierName());
        return purchaseOrder;
    }

    /**
     * 创建采购单明细
     */
    private void createPurchaseOrderItems(PurchaseOrder purchaseOrder, QuoteData quoteData) {
        List<QuoteItem> selectedItems = quoteData.getSelectedItems();
        if (selectedItems == null || selectedItems.isEmpty()) {
            return;
        }

        // 批量查询询价单明细，避免循环内逐条查询
        List<Long> inquiryItemIds = selectedItems.stream()
                .map(QuoteItem::getInquiryItemId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        Map<Long, InquiryOrderItem> inquiryItemMap = inquiryOrderItemMapper.selectBatchIds(inquiryItemIds)
                .stream().collect(Collectors.toMap(InquiryOrderItem::getId, i -> i));

        // 批量查询商品对应的要货明细（一次性按所有productId查询）
        Set<Long> productIds = inquiryItemMap.values().stream()
                .map(InquiryOrderItem::getProductId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, List<PurchaseRequestItem>> requestItemsByProductId = Collections.emptyMap();
        if (!productIds.isEmpty()) {
            requestItemsByProductId = purchaseRequestItemMapper.selectList(
                    new LambdaQueryWrapper<PurchaseRequestItem>()
                            .in(PurchaseRequestItem::getProductId, productIds))
                    .stream().collect(Collectors.groupingBy(PurchaseRequestItem::getProductId));
        }

        // 批量查询要货单主表（一次性查询所有requestId）
        Set<Long> requestIds = requestItemsByProductId.values().stream()
                .flatMap(List::stream)
                .map(PurchaseRequestItem::getRequestId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, PurchaseRequest> purchaseRequestMap = Collections.emptyMap();
        if (!requestIds.isEmpty()) {
            purchaseRequestMap = purchaseRequestMapper.selectBatchIds(requestIds)
                    .stream().collect(Collectors.toMap(PurchaseRequest::getId, pr -> pr));
        }

        final Map<Long, List<PurchaseRequestItem>> finalRequestItemsByProductId = requestItemsByProductId;
        final Map<Long, PurchaseRequest> finalPurchaseRequestMap = purchaseRequestMap;

        for (QuoteItem selectedItem : selectedItems) {
            InquiryOrderItem inquiryItem = inquiryItemMap.get(selectedItem.getInquiryItemId());
            if (inquiryItem == null) {
                continue;
            }

            List<PurchaseRequestItem> requestItems = finalRequestItemsByProductId
                    .getOrDefault(inquiryItem.getProductId(), Collections.emptyList());

            for (PurchaseRequestItem pri : requestItems) {
                PurchaseRequest pr = finalPurchaseRequestMap.get(pri.getRequestId());

                PurchaseOrderItem orderItem = new PurchaseOrderItem();
                orderItem.setOrderId(purchaseOrder.getId());
                orderItem.setQuoteItemId(selectedItem.getId()); // 填充上游明细ID
                orderItem.setStoreId(pr != null ? pr.getStoreId() : null);
                orderItem.setStoreName(pr != null ? pr.getStoreName() : "");
                orderItem.setProductId(inquiryItem.getProductId());
                orderItem.setProductName(inquiryItem.getProductName());
                orderItem.setProductCode(inquiryItem.getProductCode());
                orderItem.setSpecification(inquiryItem.getSpecification());
                orderItem.setUnit(inquiryItem.getUnit());
                orderItem.setQuantity(pri.getQuantity());
                orderItem.setUnitPrice(selectedItem.getUnitPrice() != null ? selectedItem.getUnitPrice() : BigDecimal.ZERO);
                orderItem.setSubtotal(orderItem.getUnitPrice().multiply(pri.getQuantity()));
                purchaseOrderItemMapper.insert(orderItem);
            }
        }
    }

    /**
     * 创建履约记录
     */
    public void createFulfillmentRecord(Long orderId) {
        PurchaseOrderFulfillment fulfillment = new PurchaseOrderFulfillment();
        fulfillment.setOrderId(orderId);
        fulfillment.setStage(StatusEnum.StageStatus.PICKING.getValue());
        fulfillment.setOperatorId(LoginUserUtil.getUserId());
        fulfillment.setOperatorName(Optional.ofNullable(LoginUserUtil.getUser())
                .map(SysUser::getRealName).orElse("系统"));
        fulfillmentMapper.insert(fulfillment);
    }

    /**
     * 更新相关状态（询价单、报价单、要货单）
     */
    private void updateRelatedStatus(QuoteData quoteData) {
        // 更新询价单状态为已完成
        InquiryOrder inquiryUpdate = new InquiryOrder();
        inquiryUpdate.setId(quoteData.getInquiry().getId());
        inquiryUpdate.setStatus(StatusEnum.InquiryStatus.COMPLETED.getValue());
        inquiryOrderMapper.updateById(inquiryUpdate);

        // 更新报价单状态为已中标
        Quote quoteUpdate = new Quote();
        quoteUpdate.setId(quoteData.getQuote().getId());
        quoteUpdate.setStatus(StatusEnum.QuoteStatus.WON.getValue());
        quoteMapper.updateById(quoteUpdate);

    }

    /**
     * 内部类：封装报价相关数据
     */
    @lombok.Data
    @lombok.AllArgsConstructor
    private static class QuoteData {
        /**
         * 选中的报价明细
         */
        private List<QuoteItem> selectedItems;
        /**
         * 报价单
         */
        private Quote quote;
        /**
         * 报价所属询价单
         */
        private InquiryOrder inquiry;
        /**
         * 询价单明细
         */
        private List<InquiryOrderItem> inquiryItems;
        /**
         * 采购总金额（元），为选中报价明细小计之和
         */
        private BigDecimal totalAmount;
    }

    /**
     * 同步下单前调整的采购价
     *
     * @param inquiryId    询价单 ID
     * @param priceUpdates 采购价更新列表
     */
    public void applyPriceUpdates(Long inquiryId, List<PurchasePriceUpdateItem> priceUpdates) {
        if (priceUpdates == null || priceUpdates.isEmpty()) {
            return;
        }
        log.info("[下单合并] 同步采购价 {} 条，询价单ID: {}", priceUpdates.size(), inquiryId);
        if (priceUpdates.stream()
                .anyMatch(item -> item.getQuoteItemId() == null || item.getPurchasePrice() == null)) {
            throw new BusinessException("PARAM_MISSING", "报价明细ID与采购价不能为空");
        }

        List<Long> quoteItemIds = priceUpdates.stream()
                .map(PurchasePriceUpdateItem::getQuoteItemId)
                .distinct()
                .collect(Collectors.toList());
        Map<Long, QuoteItem> quoteItemMap = quoteItemMapper.selectBatchIds(quoteItemIds).stream()
                .collect(Collectors.toMap(QuoteItem::getId, item -> item, (a, b) -> a));
        List<Long> quoteIds = quoteItemMap.values().stream()
                .map(QuoteItem::getQuoteId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        Map<Long, Quote> quoteMap = quoteIds.isEmpty() ? Collections.emptyMap()
                : quoteMapper.selectBatchIds(quoteIds).stream()
                        .collect(Collectors.toMap(Quote::getId, quote -> quote, (a, b) -> a));

        Map<Long, BigDecimal> purchasePrices = new LinkedHashMap<>();
        for (PurchasePriceUpdateItem item : priceUpdates) {
            QuoteItem quoteItem = quoteItemMap.get(item.getQuoteItemId());
            if (quoteItem == null) {
                throw new BusinessException("RESOURCE_NOT_FOUND", "报价明细不存在");
            }
            Quote quote = quoteMap.get(quoteItem.getQuoteId());
            if (quote == null || !inquiryId.equals(quote.getInquiryId())) {
                throw new BusinessException("PARAM_INVALID", "报价明细不属于当前询价单，无法调整采购价");
            }
            if (item.getPurchasePrice().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessException("PARAM_INVALID", "采购价必须大于0");
            }
            purchasePrices.put(item.getQuoteItemId(), item.getPurchasePrice());
        }
        inquiryOrderService.updateQuoteItemPurchasePrices(purchasePrices);
    }

    /**
     * 更新所有报价明细的状态（中标/未中标）
     */
    public void updateAllQuoteItemStatus(Long inquiryId, Map<Long, List<QuoteItemDTO>> wonItemsBySupplier) {
        // 1. 查询该询价单的所有报价明细
        List<QuoteDTO> allQuotes = quoteMapper.selectByInquiryId(inquiryId);
        if (allQuotes == null || allQuotes.isEmpty()) {
            return;
        }

        // 2. 收集中标的明细ID
        Set<Long> wonItemIds = wonItemsBySupplier.values().stream()
                .flatMap(List::stream)
                .map(QuoteItemDTO::getId)
                .collect(Collectors.toSet());

        // 3. 收集所有明细ID，分为中标和未中标两组
        Set<Long> lostItemIds = allQuotes.stream()
                .filter(q -> q.getItems() != null)
                .flatMap(q -> q.getItems().stream())
                .map(QuoteItemDTO::getId)
                .filter(id -> !wonItemIds.contains(id))
                .collect(Collectors.toSet());

        // 批量更新中标明细状态
        if (!wonItemIds.isEmpty()) {
            quoteItemMapper.update(null,
                    new LambdaUpdateWrapper<QuoteItem>()
                            .set(QuoteItem::getStatus, StatusEnum.QuoteStatus.WON.getValue())
                            .in(QuoteItem::getId, wonItemIds));
        }

        // 批量更新未中标明细状态
        if (!lostItemIds.isEmpty()) {
            quoteItemMapper.update(null,
                    new LambdaUpdateWrapper<QuoteItem>()
                            .set(QuoteItem::getStatus, StatusEnum.QuoteStatus.LOST.getValue())
                            .in(QuoteItem::getId, lostItemIds));
        }

        log.info("[更新报价明细状态] 中标: {} 个, 未中标: {} 个", wonItemIds.size(), lostItemIds.size());
    }

    /**
     * 更新所有报价单的状态（中标/未中标/部分中标）
     * 
     * 业务规则：
     * - 所有商品都中标 → 报价单状态 = "3-已中标"
     * - 所有商品都未中标 → 报价单状态 = "4-未中标"
     * - 部分商品中标、部分未中标 → 报价单状态 = "6-部分中标"
     */
    public void updateAllQuoteStatus(Long inquiryId, Set<Long> wonQuoteIds) {
        // 1. 查询该询价单的所有报价单
        List<Quote> allQuotes = quoteMapper.selectList(
                new LambdaQueryWrapper<Quote>()
                        .eq(Quote::getInquiryId, inquiryId));

        if (allQuotes == null || allQuotes.isEmpty()) {
            return;
        }

        // 批量查询所有报价单的明细，避免循环内逐条查询
        List<Long> allQuoteIds = allQuotes.stream().map(Quote::getId).collect(Collectors.toList());
        Map<Long, List<QuoteItem>> itemsByQuoteId = quoteItemMapper.selectList(
                new LambdaQueryWrapper<QuoteItem>()
                        .in(QuoteItem::getQuoteId, allQuoteIds))
                .stream().collect(Collectors.groupingBy(QuoteItem::getQuoteId));

        // 按新状态分组，分批次批量更新，减少UPDATE语句数量
        Map<String, List<Long>> quoteIdsByNewStatus = new HashMap<>();
        quoteIdsByNewStatus.put(StatusEnum.QuoteStatus.WON.getValue(), new ArrayList<>());
        quoteIdsByNewStatus.put(StatusEnum.QuoteStatus.LOST.getValue(), new ArrayList<>());
        quoteIdsByNewStatus.put(StatusEnum.QuoteStatus.PARTIALLY_WON.getValue(), new ArrayList<>());

        for (Quote quote : allQuotes) {
            List<QuoteItem> items = itemsByQuoteId.getOrDefault(quote.getId(), Collections.emptyList());
            if (items.isEmpty()) {
                continue;
            }

            long wonCount = items.stream()
                    .filter(item -> StatusEnum.QuoteStatus.WON.getValue().equals(item.getStatus()))
                    .count();
            long lostCount = items.stream()
                    .filter(item -> StatusEnum.QuoteStatus.LOST.getValue().equals(item.getStatus()))
                    .count();

            String newStatus;
            if (wonCount == items.size()) {
                newStatus = StatusEnum.QuoteStatus.WON.getValue();
            } else if (lostCount == items.size()) {
                newStatus = StatusEnum.QuoteStatus.LOST.getValue();
            } else {
                newStatus = StatusEnum.QuoteStatus.PARTIALLY_WON.getValue();
            }

            quoteIdsByNewStatus.computeIfAbsent(newStatus, k -> new ArrayList<>()).add(quote.getId());
            log.info("[更新报价单状态] quoteId={}, 总明细={}, 中标={}, 未中标={}, 新状态={}",
                    quote.getId(), items.size(), wonCount, lostCount, newStatus);
        }

        // 按状态分组批量更新
        for (Map.Entry<String, List<Long>> entry : quoteIdsByNewStatus.entrySet()) {
            List<Long> ids = entry.getValue();
            if (!ids.isEmpty()) {
                quoteMapper.update(null,
                        new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Quote>()
                                .set(Quote::getStatus, entry.getKey())
                                .in(Quote::getId, ids));
            }
        }
    }

    /**
     * 取第一个非空文本，两者都为空时返回空字符串
     *
     * @param primary  首选文本
     * @param fallback 备用文本
     * @return 非空文本或空字符串
     */
    public static String preferText(String primary, String fallback) {
        if (primary != null && !primary.isBlank()) {
            return primary;
        }
        if (fallback != null && !fallback.isBlank()) {
            return fallback;
        }
        return "";
    }
}
