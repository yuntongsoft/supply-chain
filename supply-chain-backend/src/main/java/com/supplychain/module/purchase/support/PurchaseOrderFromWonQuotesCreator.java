package com.supplychain.module.purchase.support;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.IdUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.DistributedLock;
import com.supplychain.common.util.IdListParser;
import com.supplychain.module.inquiry.dto.QuoteDTO;
import com.supplychain.module.inquiry.dto.QuoteItemDTO;
import com.supplychain.module.inquiry.entity.InquiryOrder;
import com.supplychain.module.inquiry.entity.InquiryOrderItem;
import com.supplychain.module.inquiry.entity.Quote;
import com.supplychain.module.inquiry.mapper.InquiryOrderItemMapper;
import com.supplychain.module.inquiry.mapper.InquiryOrderMapper;
import com.supplychain.module.inquiry.mapper.QuoteMapper;
import com.supplychain.module.purchase.entity.DemandAggregateItem;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.purchase.mapper.DemandAggregateItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.purchase.vo.PurchaseOrderCreateVO;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.mapper.StoreMapper;
import com.supplychain.module.supplier.service.SupplierManagementService;
import com.supplychain.module.system.service.SysNotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 按中标报价自动生成采购单
 *
 * @author supply-chain
 * @since 2026-11-05
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PurchaseOrderFromWonQuotesCreator {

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
     * 询价单 Mapper
     */
    private final InquiryOrderMapper inquiryOrderMapper;
    /**
     * 询价单明细 Mapper
     */
    private final InquiryOrderItemMapper inquiryOrderItemMapper;
    /**
     * 需求汇总明细 Mapper，无门店分配信息时按需求比例分摊
     */
    private final DemandAggregateItemMapper demandAggregateItemMapper;
    /**
     * 门店 Mapper，回填门店地址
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
     * 自动择优下单入口：以询价单 ID 加分布式锁，防止重复点击或并发下重复建单
     */
    public void createFromWonQuotes(PurchaseOrderCreateVO vo) {
        String lockKey = "purchase_order:auto_create:" + vo.getInquiryId();
        if (!distributedLock.tryLock(lockKey, 60)) {
            throw new BusinessException("OPERATION_NOT_ALLOWED", "该询价单正在生成采购单，请稍后重试");
        }
        try {
            transactionTemplate.executeWithoutResult(status -> doAutoCreateFromWonQuotes(vo));
        } catch (DuplicateKeyException e) {
            // 唯一索引 uk_inquiry_supplier 兜底并发建单，转业务提示避免 500
            throw new BusinessException("OPERATION_NOT_ALLOWED", "该询价单已生成采购单，请勿重复下单");
        } finally {
            distributedLock.unlock(lockKey);
        }
    }

    /**
     * 自动择优下单：先同步采购价，再按中标状态生成采购单
     */
    private void doAutoCreateFromWonQuotes(PurchaseOrderCreateVO vo) {
        Long inquiryId = vo.getInquiryId();
        log.info("[自动择优下单] 开始，询价单ID: {}", inquiryId);

        // 1. 校验询价单是否存在
        InquiryOrder inquiry = creationSupport.validateInquiryExists(inquiryId);
        Long createdCount = purchaseOrderMapper.selectCount(new LambdaQueryWrapper<PurchaseOrder>()
                .eq(PurchaseOrder::getInquiryId, inquiryId));
        if (createdCount != null && createdCount > 0) {
            throw new BusinessException("OPERATION_NOT_ALLOWED",
                    "该询价单已生成采购单，请勿重复下单；如需调整请先作废原采购单");
        }
        // 采购价与建单同一事务，建单失败时价格一并回滚
        creationSupport.applyPriceUpdates(inquiryId, vo.getPriceUpdates());

        // 2. 查询该询价单的所有报价及明细（含中标状态）
        List<QuoteDTO> quotes = quoteMapper.selectByInquiryId(inquiryId);
        if (quotes == null || quotes.isEmpty()) {
            throw new BusinessException("NO_QUOTES_FOUND", "该询价单还没有供应商报价");
        }

        // 3. 筛选出中标的报价明细，按供应商分组
        Map<Long, List<QuoteItemDTO>> wonItemsBySupplier = new HashMap<>();
        Map<Long, QuoteDTO> quoteBySupplier = new HashMap<>(); // 记录每个供应商的报价单
        
        for (QuoteDTO quote : quotes) {
            if (quote.getItems() == null || quote.getItems().isEmpty()) {
                continue;
            }

            // 筛选中标的明细（status = 3）
            List<QuoteItemDTO> wonItems = quote.getItems().stream()
                    .filter(item -> StatusEnum.QuoteStatus.WON.getValue().equals(item.getStatus()))
                    .collect(Collectors.toList());

            if (!wonItems.isEmpty()) {
                wonItemsBySupplier.put(quote.getSupplierId(), wonItems);
                quoteBySupplier.put(quote.getSupplierId(), quote); // 保存报价单引用
            }
        }

        if (wonItemsBySupplier.isEmpty()) {
            throw new BusinessException("NO_WON_ITEMS", "没有找到中标的商品，请先进行评标");
        }

        log.info("[自动择优下单] 找到 {} 个供应商的中标商品", wonItemsBySupplier.size());

        // 4. 为每个有中标商品的供应商创建采购单
        Map<Long, String> createdOrderNos = new HashMap<>(); // 记录创建的采购单号
        for (Map.Entry<Long, List<QuoteItemDTO>> entry : wonItemsBySupplier.entrySet()) {
            Long supplierId = entry.getKey();
            List<QuoteItemDTO> wonItems = entry.getValue();
            QuoteDTO quote = quoteBySupplier.get(supplierId); // 直接使用已查询的报价单

            if (quote == null) {
                log.warn("[自动择优下单] 未找到供应商 {} 的报价单，跳过", supplierId);
                continue;
            }

            // 创建单个供应商的采购单
            String orderNo = createPurchaseOrderFromWonItems(inquiry, quote, wonItems);
            createdOrderNos.put(supplierId, orderNo);
        }

        // 5. 更新所有报价明细的状态（中标/未中标）
        creationSupport.updateAllQuoteItemStatus(inquiryId, wonItemsBySupplier);

        // 6. 更新所有报价单的状态（中标/未中标）
        creationSupport.updateAllQuoteStatus(inquiryId, wonItemsBySupplier.keySet());

        // 7. 更新询价单状态为"已完成"
        inquiry.setStatus(StatusEnum.InquiryStatus.COMPLETED.getValue());
        inquiryOrderMapper.updateById(inquiry);
        log.info("[自动择优下单] 询价单 {} 状态已更新为\"已完成\"", inquiry.getInquiryNo());

        // 重新计算所有涉及供应商的统计指标（中标次数、中标率等）
        for (Long supplierId : wonItemsBySupplier.keySet()) {
            supplierManagementService.recalculateSupplierStats(supplierId);
        }
        // 也要更新未中标的供应商的统计
        for (QuoteDTO quote : quotes) {
            if (!wonItemsBySupplier.containsKey(quote.getSupplierId())) {
                supplierManagementService.recalculateSupplierStats(quote.getSupplierId());
            }
        }

        // 发送通知：中标 + 采购单下达 / 未中标
        for (Map.Entry<Long, String> entry : createdOrderNos.entrySet()) {
            sysNotificationService.notifyBidWon(entry.getKey(), inquiry.getInquiryNo());
            sysNotificationService.notifyPoCreated(entry.getKey(), entry.getValue());
        }
        for (QuoteDTO quote : quotes) {
            if (!wonItemsBySupplier.containsKey(quote.getSupplierId())) {
                sysNotificationService.notifyBidLost(quote.getSupplierId(), inquiry.getInquiryNo());
            }
        }

        log.info("[自动择优下单] 完成，询价单ID: {}", inquiryId);
    }

    /**
     * 从中标商品创建采购单
     * 优先使用评标时保存的门店分配信息
     */
    private String createPurchaseOrderFromWonItems(InquiryOrder inquiry, QuoteDTO quote, List<QuoteItemDTO> wonItems) {
        log.info("[创建采购单] 供应商: {}, 中标商品数: {}", quote.getSupplierName(), wonItems.size());

        // 1. 创建采购单主记录
        PurchaseOrder purchaseOrder = new PurchaseOrder();
        purchaseOrder.setOrderNo("PO" + IdUtil.fastSimpleUUID().substring(0, 16).toUpperCase());
        purchaseOrder.setInquiryId(inquiry.getId());
        purchaseOrder.setQuoteId(quote.getId());
        purchaseOrder.setSupplierId(quote.getSupplierId());
        purchaseOrder.setSupplierName(quote.getSupplierName());
        purchaseOrder.setStatus(StatusEnum.PurchaseOrderStatus.PENDING_DELIVERY.getValue());
        // 当前业务仅支持直配，必须显式写入，否则会走库默认值导致供应商端进入集采集配发货分支
        purchaseOrder.setDeliveryMode(0);
        purchaseOrder.setCrossDock(0);
        purchaseOrderMapper.insert(purchaseOrder);

        // 2. 使用评标时保存的门店分配信息创建采购单明细
        Map<Long, List<StoreAllocation>> savedAllocationsByQuoteItem = loadSavedAllocations(wonItems);
        Map<Long, String> savedStoreAddressMap = loadStoreAddresses(savedAllocationsByQuoteItem.values());
        FallbackAllocationSources fallbackSources = loadFallbackAllocationSources(wonItems);
        BigDecimal totalAmount = BigDecimal.ZERO;
        int createdItemCount = 0;
        for (QuoteItemDTO quoteItem : wonItems) {
            // 优先使用评标时保存的门店分配信息
            List<StoreAllocation> storeAllocations;
            
            if (savedAllocationsByQuoteItem.containsKey(quoteItem.getId())) {
                // 使用保存的分配信息
                storeAllocations = enrichStoreAddresses(savedAllocationsByQuoteItem.get(quoteItem.getId()), savedStoreAddressMap);
                log.info("[创建采购单] 商品: {}, 使用评标时保存的门店分配", quoteItem.getProductName());
            } else {
                // 如果没有保存的分配信息，则自动按比例分配（兼容旧数据）
                storeAllocations = getStoreAllocationsForQuoteItem(quoteItem, fallbackSources);
                log.warn("[创建采购单] 商品: {}, 未找到评标时的门店分配，使用自动分配", quoteItem.getProductName());
            }
            
            if (storeAllocations.isEmpty()) {
                log.warn("[创建采购单] 商品 {} 未找到门店分配信息，跳过", quoteItem.getProductName());
                continue;
            }
            
            // 同一门店可能出现在多条分配记录里，先合并数量，保证一个门店只有一条采购明细
            Map<Long, StoreAllocation> mergedAllocations = new LinkedHashMap<>();
            for (StoreAllocation allocation : storeAllocations) {
                Long storeId = allocation.getStoreId();
                if (storeId == null || allocation.getQuantity() == null
                        || allocation.getQuantity().compareTo(BigDecimal.ZERO) <= 0) {
                    log.warn("[创建采购单] 商品 {} 的门店分配数量无效，忽略，门店ID: {}",
                            quoteItem.getProductName(), storeId);
                    continue;
                }
                StoreAllocation existing = mergedAllocations.get(storeId);
                if (existing != null) {
                    existing.setQuantity(existing.getQuantity().add(allocation.getQuantity()));
                } else {
                    mergedAllocations.put(storeId, allocation);
                }
            }
            
            // 总部核定过采购价时优先使用，未定价才回退到供应商报价
            BigDecimal effectivePrice = quoteItem.getPurchasePrice() != null
                    && quoteItem.getPurchasePrice().signum() > 0
                    ? quoteItem.getPurchasePrice()
                    : quoteItem.getUnitPrice();
            if (effectivePrice == null || effectivePrice.signum() <= 0) {
                throw new BusinessException("PARAM_INVALID",
                        "商品「" + quoteItem.getProductName() + "」采购价与报价单价均无效，无法生成采购单，请核实报价数据");
            }

            // 为每个合并后的门店创建一条采购单明细
            for (StoreAllocation allocation : mergedAllocations.values()) {
                PurchaseOrderItem orderItem = new PurchaseOrderItem();
                orderItem.setOrderId(purchaseOrder.getId());
                orderItem.setQuoteItemId(quoteItem.getId()); // 填充上游明细ID
                
                // 填充门店信息
                orderItem.setStoreId(allocation.getStoreId());
                orderItem.setStoreName(allocation.getStoreName());
                orderItem.setStoreAddress(allocation.getStoreAddress());
                
                // 填充商品信息
                orderItem.setProductId(quoteItem.getProductId());
                orderItem.setProductName(quoteItem.getProductName());
                orderItem.setProductCode(quoteItem.getProductCode());
                orderItem.setSpecification(quoteItem.getSpecification());
                orderItem.setUnit(quoteItem.getUnit());
                
                // 使用汇总后的门店要货数量
                orderItem.setQuantity(allocation.getQuantity());
                orderItem.setUnitPrice(effectivePrice);
                orderItem.setSubtotal(effectivePrice.multiply(allocation.getQuantity()));
                
                // 初始化配货状态
                orderItem.setPickingStatus(StatusEnum.PickingStatus.UNPICKED.getValue()); // 0-未配货
                orderItem.setPickedQuantity(BigDecimal.ZERO);
                
                purchaseOrderItemMapper.insert(orderItem);
                totalAmount = totalAmount.add(orderItem.getSubtotal());
                createdItemCount++;
            }
        }

        if (createdItemCount == 0) {
            throw new BusinessException("NO_ORDER_ITEMS",
                    "中标商品未分配有效门店数量，无法生成采购单，请先完成门店分配");
        }

        // 3. 更新采购单总金额
        purchaseOrder.setTotalAmount(totalAmount);
        purchaseOrderMapper.updateById(purchaseOrder);

        // 4. 创建履约记录
        creationSupport.createFulfillmentRecord(purchaseOrder.getId());

        // 5. 更新报价单状态为“已中标”
        quote.setStatus(StatusEnum.QuoteStatus.WON.getValue());
        quoteMapper.updateById(BeanUtil.copyProperties(quote, Quote.class));
        log.info("[创建采购单] 订单号: {}, 供应商: {}, 总金额: {}",
                purchaseOrder.getOrderNo(), purchaseOrder.getSupplierName(), totalAmount);

        return purchaseOrder.getOrderNo();
    }

    /**
     * 通过报价明细追溯到门店分配信息
     * 追溯链路：QuoteItem → InquiryOrderItem → DemandAggregateItem → Store
     * 所需数据由调用方批量预加载，避免逐条明细查询
     */
    private List<StoreAllocation> getStoreAllocationsForQuoteItem(QuoteItemDTO quoteItem, FallbackAllocationSources sources) {
        if (quoteItem.getInquiryItemId() == null) {
            return Collections.emptyList();
        }
        InquiryOrderItem inquiryItem = sources.inquiryItemMap().get(quoteItem.getInquiryItemId());
        if (inquiryItem == null) {
            log.warn("[追溯门店分配] 询价单明细不存在，inquiryItemId: {}", quoteItem.getInquiryItemId());
            return Collections.emptyList();
        }

        List<Long> aggregateItemIds = sources.aggregateItemIdsByInquiryItemId()
                .getOrDefault(inquiryItem.getId(), Collections.emptyList());
        if (aggregateItemIds.isEmpty()) {
            log.warn("[追溯门店分配] 询价单明细未关联需求汇总，inquiryItemId: {}", inquiryItem.getId());
            return Collections.emptyList();
        }
        List<DemandAggregateItem> allAggregateItems = aggregateItemIds.stream()
                .map(sources.aggregateItemMap()::get)
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
        if (allAggregateItems.isEmpty()) {
            return Collections.emptyList();
        }

        BigDecimal totalDemand = allAggregateItems.stream()
                .map(item -> item.getTotalQuantity() != null ? item.getTotalQuantity() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (totalDemand.signum() == 0) {
            log.warn("[追溯门店分配] 商品 {} 总需求为0", quoteItem.getProductName());
            return Collections.emptyList();
        }
        BigDecimal wonQuantity = quoteItem.getQuantity();
        if (wonQuantity == null || wonQuantity.signum() <= 0) {
            log.warn("[追溯门店分配] 商品 {} 中标数量无效: {}", quoteItem.getProductName(), wonQuantity);
            return Collections.emptyList();
        }

        // 没有保存分配信息时，按中标数量比例分配门店需求
        BigDecimal allocationRatio = wonQuantity.divide(totalDemand, 4, RoundingMode.HALF_UP);
        log.info("[追溯门店分配] 商品: {}, 总需求: {}, 中标数量: {}, 分配比例: {}",
                quoteItem.getProductName(), totalDemand, wonQuantity, allocationRatio);

        List<StoreAllocation> allocations = new ArrayList<>();
        BigDecimal allocatedTotal = BigDecimal.ZERO;
        for (int i = 0; i < allAggregateItems.size(); i++) {
            DemandAggregateItem aggregateItem = allAggregateItems.get(i);
            BigDecimal allocatedQuantity;
            if (i == allAggregateItems.size() - 1) {
                allocatedQuantity = wonQuantity.subtract(allocatedTotal);
            } else {
                BigDecimal demandQuantity = aggregateItem.getTotalQuantity() != null
                        ? aggregateItem.getTotalQuantity() : BigDecimal.ZERO;
                allocatedQuantity = demandQuantity.multiply(allocationRatio).setScale(2, RoundingMode.HALF_UP);
                allocatedTotal = allocatedTotal.add(allocatedQuantity);
            }

            if (allocatedQuantity.signum() > 0) {
                StoreAllocation allocation = new StoreAllocation();
                allocation.setStoreId(aggregateItem.getStoreId());
                allocation.setStoreName(aggregateItem.getStoreName());
                allocation.setStoreAddress(sources.storeAddressMap().getOrDefault(aggregateItem.getStoreId(), ""));
                allocation.setQuantity(allocatedQuantity);
                allocations.add(allocation);

                log.debug("[追溯门店分配] 商品: {}, 门店: {}, 原始需求: {}, 分配数量: {}",
                        quoteItem.getProductName(), aggregateItem.getStoreName(),
                        aggregateItem.getTotalQuantity(), allocatedQuantity);
            }
        }
        return allocations;
    }

    /**
     * 批量解析评标时保存的门店分配
     */
    private Map<Long, List<StoreAllocation>> loadSavedAllocations(List<QuoteItemDTO> wonItems) {
        Map<Long, List<StoreAllocation>> allocationsByQuoteItem = new HashMap<>();
        for (QuoteItemDTO item : wonItems) {
            if (item.getId() != null && item.getStoreAllocations() != null && !item.getStoreAllocations().isEmpty()) {
                allocationsByQuoteItem.put(item.getId(), StoreAllocationParser.parse(item.getStoreAllocations()));
            }
        }
        return allocationsByQuoteItem;
    }

    /**
     * 批量查询门店地址
     */
    private Map<Long, String> loadStoreAddresses(Collection<List<StoreAllocation>> allocationGroups) {
        Set<Long> storeIds = allocationGroups.stream()
                .flatMap(List::stream)
                .map(StoreAllocation::getStoreId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (storeIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return storeMapper.selectBatchIds(storeIds).stream()
                .collect(Collectors.toMap(Store::getId, s -> s.getAddress() != null ? s.getAddress() : "", (a, b) -> a));
    }

    private List<StoreAllocation> enrichStoreAddresses(List<StoreAllocation> allocations, Map<Long, String> addressMap) {
        allocations.forEach(allocation ->
                allocation.setStoreAddress(addressMap.getOrDefault(allocation.getStoreId(), "")));
        return allocations;
    }

    /**
     * 批量加载旧数据回退所需的数据源
     */
    private FallbackAllocationSources loadFallbackAllocationSources(List<QuoteItemDTO> wonItems) {
        List<Long> inquiryItemIds = wonItems.stream()
                .filter(item -> item.getStoreAllocations() == null || item.getStoreAllocations().isEmpty())
                .map(QuoteItemDTO::getInquiryItemId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        if (inquiryItemIds.isEmpty()) {
            return emptyFallbackSources();
        }

        Map<Long, InquiryOrderItem> inquiryItemMap = inquiryOrderItemMapper.selectBatchIds(inquiryItemIds).stream()
                .collect(Collectors.toMap(InquiryOrderItem::getId, item -> item, (a, b) -> a));
        Map<Long, List<Long>> aggregateIdsByInquiryItemId = inquiryItemMap.values().stream()
                .collect(Collectors.toMap(InquiryOrderItem::getId,
                        item -> IdListParser.parse(item.getAggregateItemIds()), (a, b) -> a));
        Set<Long> aggregateItemIds = aggregateIdsByInquiryItemId.values().stream()
                .flatMap(List::stream)
                .collect(Collectors.toSet());
        Map<Long, DemandAggregateItem> aggregateItemMap = aggregateItemIds.isEmpty() ? Collections.emptyMap()
                : demandAggregateItemMapper.selectBatchIds(aggregateItemIds).stream()
                        .collect(Collectors.toMap(DemandAggregateItem::getId, item -> item, (a, b) -> a));
        Set<Long> storeIds = aggregateItemMap.values().stream()
                .map(DemandAggregateItem::getStoreId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, String> storeAddressMap = storeIds.isEmpty() ? Collections.emptyMap()
                : storeMapper.selectBatchIds(storeIds).stream()
                        .collect(Collectors.toMap(Store::getId, s -> s.getAddress() != null ? s.getAddress() : "", (a, b) -> a));
        return new FallbackAllocationSources(inquiryItemMap, aggregateIdsByInquiryItemId, aggregateItemMap, storeAddressMap);
    }

    private FallbackAllocationSources emptyFallbackSources() {
        return new FallbackAllocationSources(Collections.emptyMap(), Collections.emptyMap(),
                Collections.emptyMap(), Collections.emptyMap());
    }

    private record FallbackAllocationSources(
            Map<Long, InquiryOrderItem> inquiryItemMap,
            Map<Long, List<Long>> aggregateItemIdsByInquiryItemId,
            Map<Long, DemandAggregateItem> aggregateItemMap,
            Map<Long, String> storeAddressMap) {
    }
}
