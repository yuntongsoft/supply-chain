package com.supplychain.module.inquiry.support;

import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.IdListParser;
import com.supplychain.module.inquiry.entity.InquiryOrderItem;
import com.supplychain.module.inquiry.entity.QuoteItem;
import com.supplychain.module.inquiry.mapper.InquiryOrderItemMapper;
import com.supplychain.module.inquiry.mapper.QuoteItemMapper;
import com.supplychain.module.inquiry.vo.QuoteItemStoreAllocationVO;
import com.supplychain.module.purchase.entity.DemandAggregateItem;
import com.supplychain.module.purchase.mapper.DemandAggregateItemMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 评标阶段的门店分配：分配保存、自动分配与要货汇总查询
 *
 * @author supply-chain
 * @since 2026-11-05
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InquiryStoreAllocationSupport {

    /** 日期时间格式化器，格式 yyyy-MM-dd HH:mm:ss */
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** 报价明细 Mapper */
    private final QuoteItemMapper quoteItemMapper;
    /** 询价单明细 Mapper */
    private final InquiryOrderItemMapper inquiryOrderItemMapper;
    /** 要货汇总明细 Mapper，用于按商品汇总门店要货量 */
    private final DemandAggregateItemMapper demandAggregateItemMapper;

    /**
     * 更新报价明细的门店分配（评标时使用）
     * 
     * 业务流程：
     * 1. 验证报价明细是否存在
     * 2. 将门店分配列表转换为JSON格式
     * 3. 保存到 quote_item.store_allocations 字段
     */
    public void updateQuoteItemStoreAllocation(QuoteItemStoreAllocationVO vo) {
        log.info("[评标-更新门店分配] 开始处理，quoteItemId: {}", vo.getQuoteItemId());
        
        // 1. 验证报价明细是否存在
        QuoteItem quoteItem = quoteItemMapper.selectById(vo.getQuoteItemId());
        if (quoteItem == null) {
            throw new BusinessException("QUOTE_ITEM_NOT_FOUND", "报价明细不存在");
        }
        
        // 2. 验证门店分配数据
        if (vo.getStoreAllocations() == null || vo.getStoreAllocations().isEmpty()) {
            throw new BusinessException("STORE_ALLOCATIONS_EMPTY", "门店分配列表不能为空");
        }
        
        // 3. 门店需求以服务端汇总结果为准，前端传入值仅在直接询价（未关联需求汇总）时使用
        Map<Long, BigDecimal> demandByStore = getStoreDemandByStore(quoteItem.getInquiryItemId());
        Map<Long, BigDecimal> allocatedByOtherSuppliers =
                getAlreadyAllocatedQuantity(quoteItem.getInquiryItemId(), quoteItem.getId());

        Set<Long> allocatedStoreIds = new HashSet<>();
        BigDecimal totalAllocated = BigDecimal.ZERO;
        BigDecimal totalDemand = BigDecimal.ZERO;
        for (QuoteItemStoreAllocationVO.StoreAllocation allocation : vo.getStoreAllocations()) {
            Long storeId = allocation.getStoreId();
            if (!allocatedStoreIds.add(storeId)) {
                throw new BusinessException("STORE_DUPLICATED", "同一门店不能重复分配");
            }
            BigDecimal quantity = allocation.getQuantity();
            if (quantity == null || quantity.compareTo(BigDecimal.ZERO) < 0) {
                throw new BusinessException("INVALID_QUANTITY", "门店分配数量不能为空或负数");
            }
            BigDecimal demand = demandByStore.get(storeId);
            if (demand == null) {
                demand = allocation.getDemandQuantity();
                if (demand == null || demand.compareTo(BigDecimal.ZERO) < 0) {
                    throw new BusinessException("INVALID_QUANTITY", "门店要货数量不能为空或负数");
                }
            }
            allocation.setDemandQuantity(demand);

            BigDecimal remaining = demand.subtract(
                    allocatedByOtherSuppliers.getOrDefault(storeId, BigDecimal.ZERO));
            if (remaining.compareTo(BigDecimal.ZERO) < 0) {
                remaining = BigDecimal.ZERO;
            }
            if (quantity.compareTo(remaining) > 0) {
                throw new BusinessException("ALLOCATION_EXCEEDS_STORE_DEMAND",
                        String.format("门店%s分配数量 %.2f 超出剩余需求 %.2f",
                                storeId, quantity.doubleValue(), remaining.doubleValue()));
            }
            totalAllocated = totalAllocated.add(quantity);
            totalDemand = totalDemand.add(demand);
        }

        // 4. 验证总分配数量不能超过目标分配量（min(最大供货量, 门店总需求)）
        BigDecimal maxSupplyQuantity = quoteItem.getMaxSupplyQuantity();
        if (maxSupplyQuantity == null || maxSupplyQuantity.compareTo(BigDecimal.ZERO) == 0) {
            throw new BusinessException("MAX_SUPPLY_QUANTITY_ZERO", "最大供货数量为0，无法分配");
        }
        
        // 目标分配量 = min(最大供货量, 门店总需求)
        BigDecimal targetAllocationQuantity = maxSupplyQuantity.min(totalDemand);
        
        // 验证：分配数量不能超过目标分配量
        if (totalAllocated.compareTo(targetAllocationQuantity) > 0) {
            throw new BusinessException("ALLOCATION_QUANTITY_EXCEEDS_LIMIT", 
                    String.format("门店分配总量 %.2f 超过目标分配量 %.2f（最大供货量: %.2f, 门店总需求: %.2f）", 
                            totalAllocated.doubleValue(), targetAllocationQuantity.doubleValue(),
                            maxSupplyQuantity.doubleValue(), totalDemand.doubleValue()));
        }
        
        // 5. 将门店分配列表转换为JSON格式
        String allocationsJson = JSONUtil.toJsonStr(vo.getStoreAllocations());
        
        // 6. 更新报价明细的门店分配字段
        QuoteItem updateItem = new QuoteItem();
        updateItem.setId(vo.getQuoteItemId());
        updateItem.setStoreAllocations(allocationsJson);
        quoteItemMapper.updateById(updateItem);
        
        log.info("[评标-更新门店分配] 成功，quoteItemId: {}, 门店数: {}, 总数量: {}",
                vo.getQuoteItemId(), vo.getStoreAllocations().size(), totalAllocated);
    }

    /**
     * 按询价单明细关联的需求汇总，汇总各门店的原始需求（同一门店多条汇总合并）
     * 未关联需求汇总的直接询价返回空 Map，由调用方回退到请求参数
     */
    private Map<Long, BigDecimal> getStoreDemandByStore(Long inquiryItemId) {
        Map<Long, BigDecimal> demandByStore = new LinkedHashMap<>();
        if (inquiryItemId == null) {
            return demandByStore;
        }
        InquiryOrderItem inquiryItem = inquiryOrderItemMapper.selectById(inquiryItemId);
        if (inquiryItem == null) {
            return demandByStore;
        }

        List<Long> aggregateItemIds = IdListParser.parse(inquiryItem.getAggregateItemIds());
        if (aggregateItemIds.isEmpty()) {
            return demandByStore;
        }

        for (DemandAggregateItem item : demandAggregateItemMapper.selectBatchIds(aggregateItemIds)) {
            if (item.getStoreId() == null) {
                continue;
            }
            BigDecimal quantity = item.getTotalQuantity() != null ? item.getTotalQuantity() : BigDecimal.ZERO;
            demandByStore.merge(item.getStoreId(), quantity, BigDecimal::add);
        }
        return demandByStore;
    }

    /**
     * 查询某商品其他供应商已分配的数量（按门店汇总）
     * 
     * @param inquiryItemId 询价单明细ID
     * @param excludeQuoteItemId 排除的报价明细ID（当前供应商）
     * @return Map<门店ID, 已分配数量>
     */
    private Map<Long, BigDecimal> getAlreadyAllocatedQuantity(Long inquiryItemId, Long excludeQuoteItemId) {
        Map<Long, BigDecimal> allocatedByStore = new LinkedHashMap<>();
        
        // 查询同一询价单明细下的所有报价明细（即同一商品的所有供应商报价）
        LambdaQueryWrapper<QuoteItem> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(QuoteItem::getInquiryItemId, inquiryItemId);
        wrapper.ne(QuoteItem::getId, excludeQuoteItemId); // 排除当前供应商
        wrapper.isNotNull(QuoteItem::getStoreAllocations);
        
        List<QuoteItem> otherQuoteItems = quoteItemMapper.selectList(wrapper);
        
        // 解析每个供应商的门店分配信息
        for (QuoteItem item : otherQuoteItems) {
            String storeAllocationsJson = item.getStoreAllocations();
            if (storeAllocationsJson != null && !storeAllocationsJson.isEmpty()) {
                try {
                    List<QuoteItemStoreAllocationVO.StoreAllocation> allocations = 
                            JSONUtil.toList(storeAllocationsJson, QuoteItemStoreAllocationVO.StoreAllocation.class);
                    
                    for (QuoteItemStoreAllocationVO.StoreAllocation allocation : allocations) {
                        Long storeId = allocation.getStoreId();
                        BigDecimal quantity = allocation.getQuantity() != null ? allocation.getQuantity() : BigDecimal.ZERO;
                        
                        // 累加该门店的已分配数量
                        BigDecimal existing = allocatedByStore.getOrDefault(storeId, BigDecimal.ZERO);
                        allocatedByStore.put(storeId, existing.add(quantity));
                    }
                } catch (Exception e) {
                    log.warn("[评标-自动分配] 解析门店分配JSON失败: {}, error: {}", storeAllocationsJson, e.getMessage());
                }
            }
        }
        
        return allocatedByStore;
    }

    /**
     * 自动分配门店需求（按剩余需求比例）
     * 
     * 业务流程：
     * 1. 查询报价明细，获取中标数量和询价单明细ID
     * 2. 通过询价单明细追溯到需求汇总明细，获取所有门店的原始需求
     * 3. 查询该商品其他供应商已分配的数量，计算各门店剩余需求
     * 4. 按剩余需求比例分配到各门店
     * 5. 返回分配结果供前端展示和编辑
     */
    public List<QuoteItemStoreAllocationVO.StoreAllocation> autoAllocateStores(Long quoteItemId) {
        log.info("[评标-自动分配] 开始处理，quoteItemId: {}", quoteItemId);
        
        // 1. 查询报价明细
        QuoteItem quoteItem = quoteItemMapper.selectById(quoteItemId);
        if (quoteItem == null) {
            throw new BusinessException("QUOTE_ITEM_NOT_FOUND", "报价明细不存在");
        }
        
        // 2. 查询询价单明细
        InquiryOrderItem inquiryItem = inquiryOrderItemMapper.selectById(quoteItem.getInquiryItemId());
        if (inquiryItem == null) {
            throw new BusinessException("INQUIRY_ITEM_NOT_FOUND", "询价单明细不存在");
        }
        
        // 3. 解析需求汇总明细ID列表
        List<Long> aggregateItemIds = IdListParser.parse(inquiryItem.getAggregateItemIds());
        if (aggregateItemIds.isEmpty()) {
            throw new BusinessException("NO_AGGREGATE_ITEMS", "该询价单明细未关联需求汇总");
        }
        
        // 4. 批量查询需求汇总明细，避免N+1查询
        List<DemandAggregateItem> allAggregateItems = demandAggregateItemMapper.selectBatchIds(aggregateItemIds);
        
        // 计算总需求
        BigDecimal totalDemand = allAggregateItems.stream()
                .map(DemandAggregateItem::getTotalQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        
        if (totalDemand.compareTo(BigDecimal.ZERO) == 0) {
            throw new BusinessException("TOTAL_DEMAND_ZERO", "总需求为0，无法分配");
        }
        
        // 5. 查询该商品其他供应商已分配的数量
        Map<Long, BigDecimal> allocatedByStore = getAlreadyAllocatedQuantity(quoteItem.getInquiryItemId(), quoteItem.getId());
        log.info("[评标-自动分配] 已分配数量: {}", allocatedByStore);
        
        // 6. 计算各门店剩余需求和总剩余需求
        Map<Long, BigDecimal> remainingDemandByStore = new LinkedHashMap<>();
        BigDecimal totalRemainingDemand = BigDecimal.ZERO;
        
        for (DemandAggregateItem aggregateItem : allAggregateItems) {
            Long storeId = aggregateItem.getStoreId();
            BigDecimal alreadyAllocated = allocatedByStore.getOrDefault(storeId, BigDecimal.ZERO);
            BigDecimal remaining = aggregateItem.getTotalQuantity().subtract(alreadyAllocated);
            if (remaining.compareTo(BigDecimal.ZERO) < 0) {
                remaining = BigDecimal.ZERO; // 防止负数
            }
            remainingDemandByStore.put(storeId, remaining);
            totalRemainingDemand = totalRemainingDemand.add(remaining);
        }
        
        log.info("[评标-自动分配] 剩余需求: {}, 总剩余需求: {}", remainingDemandByStore, totalRemainingDemand);
        
        // 7. 计算目标分配量：取最大供货数量和剩余需求的较小值
        BigDecimal maxSupplyQuantity = quoteItem.getMaxSupplyQuantity();
        if (maxSupplyQuantity == null || maxSupplyQuantity.compareTo(BigDecimal.ZERO) == 0) {
            throw new BusinessException("MAX_SUPPLY_QUANTITY_ZERO", "最大供货数量为0，无法分配");
        }
        
        // 目标分配量 = min(最大供货量, 剩余需求)
        BigDecimal targetAllocationQuantity = maxSupplyQuantity.min(totalRemainingDemand);
        
        BigDecimal allocationRatio = BigDecimal.ZERO;
        if (totalRemainingDemand.compareTo(BigDecimal.ZERO) > 0) {
            allocationRatio = targetAllocationQuantity.divide(totalRemainingDemand, 4, BigDecimal.ROUND_HALF_UP);
        }
        
        log.info("[评标-自动分配] 商品: {}, 总需求: {}, 剩余需求: {}, 最大供货量: {}, 目标分配量: {}, 分配比例: {}",
                quoteItem.getProductName(), totalDemand, totalRemainingDemand, maxSupplyQuantity, targetAllocationQuantity, allocationRatio);
        
        // 8. 按门店ID合并相同门店的需求（保留原始需求，显示给用户）
        Map<Long, QuoteItemStoreAllocationVO.StoreAllocation> storeAllocationMap = new LinkedHashMap<>();
        
        for (DemandAggregateItem aggregateItem : allAggregateItems) {
            Long storeId = aggregateItem.getStoreId();
            
            if (storeAllocationMap.containsKey(storeId)) {
                // 已存在该门店，累加数量
                QuoteItemStoreAllocationVO.StoreAllocation existing = storeAllocationMap.get(storeId);
                existing.setDemandQuantity(existing.getDemandQuantity().add(aggregateItem.getTotalQuantity()));
            } else {
                // 新建门店记录
                QuoteItemStoreAllocationVO.StoreAllocation allocation = new QuoteItemStoreAllocationVO.StoreAllocation();
                allocation.setStoreId(storeId);
                allocation.setStoreName(aggregateItem.getStoreName());
                allocation.setDemandQuantity(aggregateItem.getTotalQuantity());
                allocation.setQuantity(BigDecimal.ZERO); // 先设为0，后续计算
                storeAllocationMap.put(storeId, allocation);
            }
        }
        
        // 9. 按剩余需求比例分配到各门店
        List<QuoteItemStoreAllocationVO.StoreAllocation> mergedAllocations = new ArrayList<>(storeAllocationMap.values());
        BigDecimal allocatedTotal = BigDecimal.ZERO;
        
        for (int i = 0; i < mergedAllocations.size(); i++) {
            QuoteItemStoreAllocationVO.StoreAllocation allocation = mergedAllocations.get(i);
            
            // 获取该门店的剩余需求
            BigDecimal remainingDemand = remainingDemandByStore.getOrDefault(allocation.getStoreId(), BigDecimal.ZERO);
            
            // 按剩余需求比例计算该门店的分配数量
            BigDecimal allocatedQuantity;
            if (remainingDemand.compareTo(BigDecimal.ZERO) == 0) {
                // 该门店需求已被其他供应商满足，分配0
                allocatedQuantity = BigDecimal.ZERO;
            } else if (i == mergedAllocations.size() - 1) {
                // 最后一个门店：使用剩余分配量，但不能超过该门店自己的剩余需求
                allocatedQuantity = targetAllocationQuantity.subtract(allocatedTotal).min(remainingDemand);
            } else {
                // 其他门店：按剩余需求比例计算
                allocatedQuantity = remainingDemand
                        .multiply(allocationRatio)
                        .setScale(2, BigDecimal.ROUND_HALF_UP);
                allocatedTotal = allocatedTotal.add(allocatedQuantity);
            }
            
            allocation.setQuantity(allocatedQuantity);
            
            log.debug("[评标-自动分配] 门店: {}, 要货数量: {}, 剩余需求: {}, 分配数量: {}",
                    allocation.getStoreName(), allocation.getDemandQuantity(), remainingDemand, allocatedQuantity);
        }
        
        log.info("[评标-自动分配] 完成，quoteItemId: {}, 门店数: {}", quoteItemId, mergedAllocations.size());
        return mergedAllocations;
    }

    /**
     * 查询报价明细对应商品的待分配要货汇总明细，按门店合并数量
     * 数据来源包含询价单明细已关联的要货汇总记录，以及同商品当前仍待询价的记录，可按创建日期过滤
     *
     * @param quoteItemId 报价明细ID
     * @param startDate   要货记录创建日期起（yyyy-MM-dd），可为空
     * @param endDate     要货记录创建日期止（yyyy-MM-dd），可为空
     * @return 按门店合并后的要货汇总明细列表
     */
    public List<DemandAggregateItem> getDemandItemsForAllocation(Long quoteItemId, String startDate, String endDate) {
        log.info("[查询商品要货汇总] quoteItemId: {}, startDate: {}, endDate: {}", quoteItemId, startDate, endDate);

        QuoteItem quoteItem = quoteItemMapper.selectById(quoteItemId);
        if (quoteItem == null) {
            throw new BusinessException("RESOURCE_NOT_FOUND", "报价明细不存在");
        }
        Long productId = quoteItem.getProductId();
        Long inquiryItemId = quoteItem.getInquiryItemId();

        Set<Long> existingDemandIds = new HashSet<>();
        if (inquiryItemId != null) {
            InquiryOrderItem inquiryItem = inquiryOrderItemMapper.selectById(inquiryItemId);
            if (inquiryItem != null) {
                existingDemandIds.addAll(IdListParser.parse(inquiryItem.getAggregateItemIds()));
            }
        }

        Set<Long> allIds = new HashSet<>();
        LambdaQueryWrapper<DemandAggregateItem> wrapper = new LambdaQueryWrapper<DemandAggregateItem>()
                .eq(DemandAggregateItem::getProductId, productId)
                .eq(DemandAggregateItem::getInquiryStatus, StatusEnum.DemandAggregateStatus.PENDING.getValue());

        String filterStartStr = null;
        String filterEndStr = null;
        if (startDate != null && !startDate.isEmpty()) {
            filterStartStr = startDate + " 00:00:00";
        }
        if (endDate != null && !endDate.isEmpty()) {
            filterEndStr = endDate + " 23:59:59";
        }
        if (filterStartStr != null) {
            wrapper.ge(DemandAggregateItem::getCreateTime, filterStartStr);
        }
        if (filterEndStr != null) {
            wrapper.le(DemandAggregateItem::getCreateTime, filterEndStr);
        }

        for (DemandAggregateItem item : demandAggregateItemMapper.selectList(wrapper)) {
            allIds.add(item.getId());
        }

        if (filterStartStr != null || filterEndStr != null) {
            Map<Long, DemandAggregateItem> existingItemMap = existingDemandIds.isEmpty()
                    ? Collections.emptyMap()
                    : demandAggregateItemMapper.selectBatchIds(existingDemandIds).stream()
                            .collect(Collectors.toMap(DemandAggregateItem::getId, i -> i, (a, b) -> a));
            for (Long id : existingDemandIds) {
                DemandAggregateItem item = existingItemMap.get(id);
                if (item != null && item.getCreateTime() != null) {
                    String createTimeStr = item.getCreateTime().format(DATE_TIME_FORMATTER);
                    if ((filterStartStr == null || createTimeStr.compareTo(filterStartStr) >= 0)
                            && (filterEndStr == null || createTimeStr.compareTo(filterEndStr) <= 0)) {
                        allIds.add(id);
                    }
                }
            }
        } else {
            allIds.addAll(existingDemandIds);
        }

        if (allIds.isEmpty()) {
            return new ArrayList<>();
        }

        List<DemandAggregateItem> allItems = demandAggregateItemMapper.selectBatchIds(allIds);

        Map<Long, DemandAggregateItem> mergedByStore = new LinkedHashMap<>();
        for (DemandAggregateItem item : allItems) {
            Long storeId = item.getStoreId();
            if (storeId == null) continue;
            DemandAggregateItem existing = mergedByStore.get(storeId);
            if (existing == null) {
                DemandAggregateItem merged = new DemandAggregateItem();
                merged.setStoreId(storeId);
                merged.setStoreName(item.getStoreName());
                merged.setProductId(item.getProductId());
                merged.setProductName(item.getProductName());
                merged.setProductCode(item.getProductCode());
                merged.setSpecification(item.getSpecification());
                merged.setUnit(item.getUnit());
                merged.setTotalQuantity(item.getTotalQuantity() != null ? item.getTotalQuantity() : BigDecimal.ZERO);
                merged.setInquiryStatus(item.getInquiryStatus());
                merged.setDemandItemIds(new ArrayList<>());
                merged.getDemandItemIds().add(item.getId());
                mergedByStore.put(storeId, merged);
            } else {
                BigDecimal addQty = item.getTotalQuantity() != null ? item.getTotalQuantity() : BigDecimal.ZERO;
                existing.setTotalQuantity(existing.getTotalQuantity().add(addQty));
                existing.getDemandItemIds().add(item.getId());
            }
        }

        return new ArrayList<>(mergedByStore.values());
    }
}
