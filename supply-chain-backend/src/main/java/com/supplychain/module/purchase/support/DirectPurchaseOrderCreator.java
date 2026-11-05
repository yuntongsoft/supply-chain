package com.supplychain.module.purchase.support;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.IdUtil;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.enums.InquiryModeEnum;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.DistributedLock;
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
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.purchase.vo.DirectPurchaseOrderCreateVO;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.mapper.StoreMapper;
import com.supplychain.module.supplier.service.SupplierManagementService;
import com.supplychain.module.system.service.SysNotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 直接询价模式下按门店要货数量生成采购单
 *
 * @author supply-chain
 * @since 2026-11-05
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DirectPurchaseOrderCreator {

    /**
     * 采购单 Mapper
     */
    private final PurchaseOrderMapper purchaseOrderMapper;
    /**
     * 采购单明细 Mapper
     */
    private final PurchaseOrderItemMapper purchaseOrderItemMapper;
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
     * 门店 Mapper
     */
    private final StoreMapper storeMapper;
    /**
     * 供应商管理服务
     */
    private final SupplierManagementService supplierManagementService;
    /**
     * 系统通知服务
     */
    private final SysNotificationService sysNotificationService;
    /**
     * 分布式锁
     */
    private final DistributedLock distributedLock;
    /**
     * 采购单创建公共支撑
     */
    private final PurchaseOrderCreationSupport creationSupport;
    /**
     * 事务模板，锁内提交后再释放锁，避免并发窗口
     */
    private final TransactionTemplate transactionTemplate;

    /**
     * 直接询价模式下按门店要货数量生成采购单
     * <p>
     * 以询价单 ID 加分布式锁，防止重复点击或并发下重复下单
     * </p>
     *
     * @param vo 直接下单参数，含询价单 ID、门店要货数量、配送模式与越库标记
     */
    public void createFromDirectInquiry(DirectPurchaseOrderCreateVO vo) {
        log.info("[直接询价下单] 开始，询价单ID: {}, 配送模式: {}, 是否越库: {}, 门店数量明细数: {}",
                vo.getInquiryId(), vo.getDeliveryMode(), vo.getCrossDock(),
                vo.getStoreQuantities() != null ? vo.getStoreQuantities().size() : 0);

        String lockKey = "purchase_order:direct_create:" + vo.getInquiryId();
        if (!distributedLock.tryLock(lockKey, 60)) {
            throw new BusinessException("OPERATION_NOT_ALLOWED", "该询价单正在生成采购单，请稍后重试");
        }
        try {
            // 采购价与建单同一事务，事务提交后才释放锁
            transactionTemplate.executeWithoutResult(status -> {
                creationSupport.applyPriceUpdates(vo.getInquiryId(), vo.getPriceUpdates());
                doCreateFromDirectInquiry(vo);
            });
        } finally {
            distributedLock.unlock(lockKey);
        }
    }

    /**
     * 直接询价下单的实际执行逻辑：校验询价模式、重复下单与门店数量，
     * 按供应商分别建单、回写报价与询价状态、回填询价明细数量并发送通知
     *
     * @param vo 直接下单参数
     */
    private void doCreateFromDirectInquiry(DirectPurchaseOrderCreateVO vo) {
        InquiryOrder inquiry = creationSupport.validateInquiryExists(vo.getInquiryId());
        if (!InquiryModeEnum.DIRECT.getCode().equals(inquiry.getInquiryMode())) {
            throw new BusinessException("PARAM_INVALID", "该询价单不是直接询价模式，请使用择优下单");
        }
        if (vo.getStoreQuantities() == null || vo.getStoreQuantities().isEmpty()) {
            throw new BusinessException("PARAM_MISSING", "请至少填写一个门店的要货数量");
        }
        Long createdCount = purchaseOrderMapper.selectCount(new LambdaQueryWrapper<PurchaseOrder>()
                .eq(PurchaseOrder::getInquiryId, vo.getInquiryId()));
        if (createdCount != null && createdCount > 0) {
            throw new BusinessException("OPERATION_NOT_ALLOWED",
                    "该询价单已生成采购单，请勿重复下单；如需调整请先作废原采购单");
        }

        List<QuoteDTO> quotes = quoteMapper.selectByInquiryId(vo.getInquiryId());
        if (quotes == null || quotes.isEmpty()) {
            throw new BusinessException("RESOURCE_NOT_FOUND", "该询价单还没有供应商报价");
        }

        Map<Long, List<QuoteItemDTO>> wonItemsBySupplier = new HashMap<>();
        Map<Long, QuoteDTO> quoteBySupplier = new HashMap<>();
        for (QuoteDTO quote : quotes) {
            if (quote.getItems() == null || quote.getItems().isEmpty()) {
                continue;
            }
            List<QuoteItemDTO> wonItems = quote.getItems().stream()
                    .filter(item -> StatusEnum.QuoteStatus.WON.getValue().equals(item.getStatus()))
                    .collect(Collectors.toList());
            if (!wonItems.isEmpty()) {
                wonItemsBySupplier.put(quote.getSupplierId(), wonItems);
                quoteBySupplier.put(quote.getSupplierId(), quote);
            }
        }
        if (wonItemsBySupplier.isEmpty()) {
            throw new BusinessException("OPERATION_NOT_ALLOWED", "没有找到中标的商品，请先进行评标");
        }

        Map<Long, List<DirectPurchaseOrderCreateVO.StoreQuantityItem>> storeQtyByQuoteItemId = new HashMap<>();
        for (DirectPurchaseOrderCreateVO.StoreQuantityItem sqi : vo.getStoreQuantities()) {
            storeQtyByQuoteItemId
                    .computeIfAbsent(sqi.getQuoteItemId(), k -> new ArrayList<>())
                    .add(sqi);
        }

        Set<Long> allStoreIds = vo.getStoreQuantities().stream()
                .map(DirectPurchaseOrderCreateVO.StoreQuantityItem::getStoreId)
                .collect(Collectors.toSet());
        Map<Long, Store> storeMap = new HashMap<>();
        if (!allStoreIds.isEmpty()) {
            for (Store s : storeMapper.selectBatchIds(allStoreIds)) {
                storeMap.put(s.getId(), s);
            }
        }

        Map<Long, QuoteItemDTO> wonQuoteItemMap = new HashMap<>();
        for (List<QuoteItemDTO> items : wonItemsBySupplier.values()) {
            for (QuoteItemDTO item : items) {
                wonQuoteItemMap.put(item.getId(), item);
            }
        }
        for (DirectPurchaseOrderCreateVO.StoreQuantityItem sqi : vo.getStoreQuantities()) {
            if (!storeMap.containsKey(sqi.getStoreId())) {
                throw new BusinessException("RESOURCE_NOT_FOUND", "门店不存在：" + sqi.getStoreId());
            }
            QuoteItemDTO wonItem = wonQuoteItemMap.get(sqi.getQuoteItemId());
            if (wonItem == null) {
                throw new BusinessException("RESOURCE_NOT_FOUND", "报价明细不存在或未中标：" + sqi.getQuoteItemId());
            }
            BigDecimal qty = sqi.getQuantity();
            if (qty == null || qty.signum() <= 0) {
                throw new BusinessException("PARAM_INVALID", "要货数量必须大于 0");
            }
            if (wonItem.getMaxSupplyQuantity() != null && wonItem.getMaxSupplyQuantity().signum() > 0
                    && qty.compareTo(wonItem.getMaxSupplyQuantity()) > 0) {
                throw new BusinessException("PARAM_INVALID",
                        "商品「" + wonItem.getProductName() + "」要货数量 " + qty.toPlainString()
                                + " 超过供应商可供量 " + wonItem.getMaxSupplyQuantity().toPlainString());
            }
            if (sqi.getPurchasePrice() != null && sqi.getPurchasePrice().signum() <= 0) {
                throw new BusinessException("PARAM_INVALID",
                        "商品「" + wonItem.getProductName() + "」协商单价必须大于 0");
            }
        }

        Map<Long, String> createdOrderNos = new HashMap<>();
        for (Map.Entry<Long, List<QuoteItemDTO>> entry : wonItemsBySupplier.entrySet()) {
            Long supplierId = entry.getKey();
            List<QuoteItemDTO> wonItems = entry.getValue();
            QuoteDTO quote = quoteBySupplier.get(supplierId);
            if (quote == null) {
                continue;
            }
            boolean hasStoreQty = wonItems.stream().anyMatch(w -> {
                List<DirectPurchaseOrderCreateVO.StoreQuantityItem> q = storeQtyByQuoteItemId.get(w.getId());
                return q != null && !q.isEmpty();
            });
            if (!hasStoreQty) {
                log.warn("[直接询价下单] 供应商 {} 的中标商品没有门店要货数量，跳过建单", supplierId);
                continue;
            }

            String orderNo = createPurchaseOrderFromDirectInquiryItems(
                    inquiry, quote, wonItems, storeQtyByQuoteItemId, storeMap,
                    vo.getDeliveryMode() != null ? vo.getDeliveryMode() : 0,
                    vo.getCrossDock() != null ? vo.getCrossDock() : 0);
            createdOrderNos.put(supplierId, orderNo);
        }
        if (createdOrderNos.isEmpty()) {
            throw new BusinessException("PARAM_INVALID", "没有匹配到可下单的中标明细，未生成采购单");
        }

        creationSupport.updateAllQuoteItemStatus(vo.getInquiryId(), wonItemsBySupplier);
        creationSupport.updateAllQuoteStatus(vo.getInquiryId(), wonItemsBySupplier.keySet());

        inquiry.setStatus(StatusEnum.InquiryStatus.COMPLETED.getValue());
        inquiryOrderMapper.updateById(inquiry);
        log.info("[直接询价下单] 询价单 {} 状态已更新为\"已完成\"", inquiry.getInquiryNo());

        Map<Long, BigDecimal> inquiryItemQtyMap = new HashMap<>();
        for (List<QuoteItemDTO> items : wonItemsBySupplier.values()) {
            for (QuoteItemDTO wonItem : items) {
                Long inquiryItemId = wonItem.getInquiryItemId();
                if (inquiryItemId == null) continue;
                List<DirectPurchaseOrderCreateVO.StoreQuantityItem> storeQties =
                        storeQtyByQuoteItemId.get(wonItem.getId());
                if (storeQties == null || storeQties.isEmpty()) continue;
                BigDecimal itemTotal = storeQties.stream()
                        .map(DirectPurchaseOrderCreateVO.StoreQuantityItem::getQuantity)
                        .filter(q -> q != null && q.compareTo(BigDecimal.ZERO) > 0)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                inquiryItemQtyMap.merge(inquiryItemId, itemTotal, BigDecimal::add);
            }
        }
        if (!inquiryItemQtyMap.isEmpty()) {
            for (Map.Entry<Long, BigDecimal> entry : inquiryItemQtyMap.entrySet()) {
                InquiryOrderItem qtyUpdate = new InquiryOrderItem();
                qtyUpdate.setId(entry.getKey());
                qtyUpdate.setQuantity(entry.getValue());
                inquiryOrderItemMapper.updateById(qtyUpdate);
            }
            log.info("[直接询价下单] 已回写 {} 条询价明细数量", inquiryItemQtyMap.size());
        }

        for (QuoteDTO quote : quotes) {
            if (quote.getSupplierId() != null) {
                supplierManagementService.recalculateSupplierStats(quote.getSupplierId());
            }
        }
        String inquiryNo = inquiry.getInquiryNo();
        for (Map.Entry<Long, String> entry : createdOrderNos.entrySet()) {
            sysNotificationService.notifyBidWon(entry.getKey(), inquiryNo);
            sysNotificationService.notifyPoCreated(entry.getKey(), entry.getValue());
        }
        for (QuoteDTO quote : quotes) {
            if (quote.getSupplierId() != null && !wonItemsBySupplier.containsKey(quote.getSupplierId())) {
                sysNotificationService.notifyBidLost(quote.getSupplierId(), inquiryNo);
            }
        }

        log.info("[直接询价下单] 完成，询价单ID: {}, 生成采购单数: {}", vo.getInquiryId(), createdOrderNos.size());
    }

    /**
     * 按门店要货明细为单个供应商生成采购单，并把协商单价、门店分配回写到报价明细
     *
     * @param inquiry                询价单
     * @param quote                  供应商报价单
     * @param wonItems               该供应商中标的报价明细
     * @param storeQtyByQuoteItemId  报价明细到门店要货数量的映射
     * @param storeMap               门店 ID 到门店信息的映射
     * @param deliveryMode           配送模式
     * @param crossDock              是否越库，0-否 1-是
     * @return 生成的采购单号
     */
    private String createPurchaseOrderFromDirectInquiryItems(
            InquiryOrder inquiry, QuoteDTO quote, List<QuoteItemDTO> wonItems,
            Map<Long, List<DirectPurchaseOrderCreateVO.StoreQuantityItem>> storeQtyByQuoteItemId,
            Map<Long, Store> storeMap, Integer deliveryMode, Integer crossDock) {
        log.info("[创建采购单(直接询价)] 供应商: {}, 中标商品数: {}, 配送模式: {}, 是否越库: {}",
                quote.getSupplierName(), wonItems.size(), deliveryMode, crossDock);

        Set<Long> inquiryItemIds = wonItems.stream()
                .map(QuoteItemDTO::getInquiryItemId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, InquiryOrderItem> inquiryItemMap = Collections.emptyMap();
        if (!inquiryItemIds.isEmpty()) {
            inquiryItemMap = inquiryOrderItemMapper.selectBatchIds(inquiryItemIds).stream()
                    .collect(Collectors.toMap(InquiryOrderItem::getId, i -> i));
        }

        List<PurchaseOrderItem> orderItems = new ArrayList<>();
        BigDecimal totalAmount = BigDecimal.ZERO;
        for (QuoteItemDTO quoteItem : wonItems) {
            List<DirectPurchaseOrderCreateVO.StoreQuantityItem> storeQties =
                    storeQtyByQuoteItemId.get(quoteItem.getId());
            if (storeQties == null || storeQties.isEmpty()) {
                continue;
            }

            InquiryOrderItem inquiryItem = quoteItem.getInquiryItemId() != null
                    ? inquiryItemMap.get(quoteItem.getInquiryItemId()) : null;
            String productName = PurchaseOrderCreationSupport.preferText(quoteItem.getProductName(),
                    inquiryItem != null ? inquiryItem.getProductName() : null);
            String productCode = PurchaseOrderCreationSupport.preferText(quoteItem.getProductCode(),
                    inquiryItem != null ? inquiryItem.getProductCode() : null);
            String specification = PurchaseOrderCreationSupport.preferText(quoteItem.getSpecification(),
                    inquiryItem != null ? inquiryItem.getSpecification() : null);
            String unit = PurchaseOrderCreationSupport.preferText(quoteItem.getUnit(),
                    inquiryItem != null ? inquiryItem.getUnit() : null);

            BigDecimal itemTotalQty = BigDecimal.ZERO;
            BigDecimal itemTotalAmount = BigDecimal.ZERO;

            for (DirectPurchaseOrderCreateVO.StoreQuantityItem sqi : storeQties) {
                Store store = storeMap.get(sqi.getStoreId());
                if (store == null) {
                    continue;
                }
                if (sqi.getQuantity() == null || sqi.getQuantity().compareTo(BigDecimal.ZERO) <= 0) {
                    continue;
                }

                PurchaseOrderItem orderItem = new PurchaseOrderItem();
                orderItem.setQuoteItemId(quoteItem.getId());
                orderItem.setStoreId(sqi.getStoreId());
                orderItem.setStoreName(store.getStoreName());
                orderItem.setStoreAddress(store.getAddress());
                orderItem.setProductId(quoteItem.getProductId());
                orderItem.setProductName(productName);
                orderItem.setProductCode(productCode);
                orderItem.setSpecification(specification);
                orderItem.setUnit(unit);
                orderItem.setQuantity(sqi.getQuantity());

                if (sqi.getPurchasePrice() != null && sqi.getPurchasePrice().signum() <= 0) {
                    throw new BusinessException("PARAM_INVALID",
                            "商品「" + quoteItem.getProductName() + "」协商单价必须大于 0");
                }
                BigDecimal effectivePrice = sqi.getPurchasePrice() != null
                        ? sqi.getPurchasePrice() : quoteItem.getUnitPrice();
                if (effectivePrice == null || effectivePrice.signum() <= 0) {
                    throw new BusinessException("PARAM_INVALID",
                            "商品「" + quoteItem.getProductName() + "」报价单价异常，无法生成采购单，请核实报价数据");
                }
                orderItem.setUnitPrice(effectivePrice);
                orderItem.setSubtotal(effectivePrice.multiply(sqi.getQuantity())
                        .setScale(2, java.math.RoundingMode.HALF_UP));
                orderItem.setPickingStatus(StatusEnum.PickingStatus.UNPICKED.getValue());
                orderItem.setPickedQuantity(BigDecimal.ZERO);

                orderItems.add(orderItem);
                totalAmount = totalAmount.add(orderItem.getSubtotal());
                itemTotalQty = itemTotalQty.add(sqi.getQuantity());
                itemTotalAmount = itemTotalAmount.add(orderItem.getSubtotal());
            }

            if (itemTotalQty.compareTo(BigDecimal.ZERO) > 0) {
                List<Map<String, Object>> storeAllocations = storeQties.stream()
                        .filter(sqi -> sqi.getQuantity() != null && sqi.getQuantity().compareTo(BigDecimal.ZERO) > 0)
                        .map(sqi -> {
                            Map<String, Object> map = new HashMap<>();
                            map.put("storeId", sqi.getStoreId());
                            Store s = storeMap.get(sqi.getStoreId());
                            map.put("storeName", s != null ? s.getStoreName() : null);
                            map.put("quantity", sqi.getQuantity());
                            return map;
                        })
                        .collect(Collectors.toList());

                QuoteItem updateItem = new QuoteItem();
                updateItem.setId(quoteItem.getId());
                updateItem.setPurchaseQuantity(itemTotalQty);
                updateItem.setStoreAllocations(JSONUtil.toJsonStr(storeAllocations));
                updateItem.setSubtotal(itemTotalAmount);
                if (quoteItemMapper.updateById(updateItem) == 0) {
                    throw new BusinessException("RESOURCE_NOT_FOUND", "报价明细不存在或已被删除");
                }
            }
        }

        if (orderItems.isEmpty()) {
            throw new BusinessException("PARAM_INVALID",
                    "供应商[" + quote.getSupplierName() + "]没有有效的门店要货数量，无法生成采购单");
        }

        PurchaseOrder purchaseOrder = new PurchaseOrder();
        purchaseOrder.setOrderNo("PO" + IdUtil.fastSimpleUUID().substring(0, 16).toUpperCase());
        purchaseOrder.setInquiryId(inquiry.getId());
        purchaseOrder.setQuoteId(quote.getId());
        purchaseOrder.setSupplierId(quote.getSupplierId());
        purchaseOrder.setSupplierName(quote.getSupplierName());
        purchaseOrder.setStatus(StatusEnum.PurchaseOrderStatus.PENDING_DELIVERY.getValue());
        purchaseOrder.setDeliveryMode(deliveryMode);
        purchaseOrder.setCrossDock(crossDock != null ? crossDock : 0);
        purchaseOrder.setTotalAmount(totalAmount);
        purchaseOrderMapper.insert(purchaseOrder);

        for (PurchaseOrderItem orderItem : orderItems) {
            orderItem.setOrderId(purchaseOrder.getId());
            purchaseOrderItemMapper.insert(orderItem);
        }

        creationSupport.createFulfillmentRecord(purchaseOrder.getId());

        quote.setStatus(StatusEnum.QuoteStatus.WON.getValue());
        quoteMapper.updateById(BeanUtil.copyProperties(quote, Quote.class));

        log.info("[创建采购单(直接询价)] 订单号: {}, 供应商: {}, 明细数: {}, 总金额: {}",
                purchaseOrder.getOrderNo(), purchaseOrder.getSupplierName(), orderItems.size(), totalAmount);
        return purchaseOrder.getOrderNo();
    }
}
