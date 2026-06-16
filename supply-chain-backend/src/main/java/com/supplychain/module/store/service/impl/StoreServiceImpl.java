package com.supplychain.module.store.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.store.dto.StoreStatisticsDTO;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.purchase.entity.PurchaseRequest;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.entity.StoreAccount;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.purchase.mapper.PurchaseRequestMapper;
import com.supplychain.module.store.mapper.StoreAccountMapper;
import com.supplychain.module.store.mapper.StoreMapper;
import com.supplychain.module.store.service.StoreService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 门店 Service 实现
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StoreServiceImpl implements StoreService {

    private final StoreMapper storeMapper;
    private final PurchaseRequestMapper purchaseRequestMapper;
    private final PurchaseOrderItemMapper purchaseOrderItemMapper;
    private final PurchaseOrderMapper purchaseOrderMapper;
    private final StoreAccountMapper storeAccountMapper;

    @Override
    public PageResult<Store> page(PageParam param, String keyword, String region, String level, Integer status) {
        Page<Store> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<Store> wrapper = new LambdaQueryWrapper<Store>()
                .like(keyword != null && !keyword.isEmpty(), Store::getStoreName, keyword)
                .eq(region != null && !region.isEmpty(), Store::getRegion, region)
                .eq(level != null && !level.isEmpty(), Store::getLevel, level)
                .eq(status != null, Store::getStatus, status)
                .orderByDesc(Store::getCreateTime);
        Page<Store> result = storeMapper.selectPage(page, wrapper);
        fillRequestCount(result.getRecords());
        return PageResult.of(result.getRecords(), result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    @Override
    public Store getById(Long id) {
        Store store = storeMapper.selectById(id);
        fillRequestCount(Arrays.asList(store));
        return store;
    }

    /**
     * 设置门店本月要货数（批量查询，提高效率）
     */
    private void fillRequestCount(List<Store> stores) {
        if (stores == null || stores.isEmpty()) {
            return;
        }
        
        // 获取所有门店ID
        List<Long> storeIds = stores.stream()
                .map(Store::getId)
                .collect(Collectors.toList());
        
        // 获取本月的开始和结束时间
        LocalDate now = java.time.LocalDate.now();
        LocalDateTime monthStart = now.withDayOfMonth(1).atStartOfDay();
        LocalDateTime monthEnd = now.plusMonths(1).withDayOfMonth(1).minusDays(1).atTime(23, 59, 59);
        
        // 批量查询所有门店的要货数量（一次SQL查询）
        List<Map<String, Object>> countResult = purchaseRequestMapper.countByStoreIds(storeIds, monthStart, monthEnd);
        
        // 将结果转换为Map便于查找
        Map<Long, Integer> countMap = new HashMap<>();
        for (Map<String, Object> map : countResult) {
            Long storeId = ((Number) map.get("storeId")).longValue();
            Integer count = ((Number) map.get("requestCount")).intValue();
            countMap.put(storeId, count);
        }
        
        // 设置每个门店的要货数量
        for (Store store : stores) {
            store.setRequestCount(countMap.getOrDefault(store.getId(), 0));
        }
    }

    @Override
    public void save(Store store) {
        storeMapper.insert(store);
    }

    @Override
    public void update(Store store) {
        storeMapper.updateById(store);
    }

    @Override
    public void updateStatus(Long id, String status) {
        Store store = new Store();
        store.setId(id);
        store.setStatus(status);
        storeMapper.updateById(store);
    }

    @Override
    public StoreStatisticsDTO getStatistics(Long storeId) {
        log.info("[门店统计] 查询门店ID: {} 的统计数据", storeId);
        
        // 1. 要货单总数
        long requestCount = purchaseRequestMapper.selectCount(
                new LambdaQueryWrapper<PurchaseRequest>()
                        .eq(PurchaseRequest::getStoreId, storeId));

        // 2. ⭐ 收货次数 & 累计采购金额：按门店明细级别统计
    List<PurchaseOrderItem> receivedItems = purchaseOrderItemMapper.selectList(
            new LambdaQueryWrapper<PurchaseOrderItem>()
                    .eq(PurchaseOrderItem::getStoreId, storeId)
                    .eq(PurchaseOrderItem::getPickingStatus, StatusEnum.ReceivingStatus.RECEIVED.getValue()));  // 门店级已收货
    
    // 收货次数：去重后的订单数量
    int receiveCount = (int) receivedItems.stream()
            .map(PurchaseOrderItem::getOrderId)
            .distinct()
            .count();
    
    // 累计采购金额：该门店的实际采购金额
    BigDecimal totalPurchaseAmount = receivedItems.stream()
            .map(item -> {
                // 计算该明细的金额：单价 * 数量
                if (item.getUnitPrice() != null && item.getQuantity() != null) {
                    return item.getUnitPrice().multiply(item.getQuantity());
                }
                return BigDecimal.ZERO;
            })
            .reduce(BigDecimal.ZERO, BigDecimal::add);

        // 4. 账号数量
        long accountCount = storeAccountMapper.selectCount(
                new LambdaQueryWrapper<StoreAccount>()
                        .eq(StoreAccount::getStoreId, storeId));

        return StoreStatisticsDTO.builder()
                .totalRequests((int) requestCount)
                .pendingRequests(0)
                .totalOrders(receiveCount)
                .pendingOrders(0)
                .monthlyPurchaseAmount(BigDecimal.ZERO)
                .totalPurchaseAmount(totalPurchaseAmount)
                .totalReceived(receiveCount)
                .accountCount((int) accountCount)
                .build();
    }

    @Override
    public void delete(Long id) {
        log.info("[门店删除] 删除门店ID: {}", id);
        
        // 检查门店是否存在
        Store store = storeMapper.selectById(id);
        if (store == null) {
            throw new BusinessException("门店不存在");
        }
        
        // 检查是否有关联账号
        long accountCount = storeAccountMapper.selectCount(
                new LambdaQueryWrapper<StoreAccount>()
                        .eq(StoreAccount::getStoreId, id));
        if (accountCount > 0) {
            throw new BusinessException("该门店下存在账号，无法删除");
        }
        
        // 检查是否有要货单
        long requestCount = purchaseRequestMapper.selectCount(
                new LambdaQueryWrapper<PurchaseRequest>()
                        .eq(PurchaseRequest::getStoreId, id));
        if (requestCount > 0) {
            throw new BusinessException("该门店下存在要货单，无法删除");
        }
        
        // 检查是否有采购订单
        long orderItemCount = purchaseOrderItemMapper.selectCount(
                new LambdaQueryWrapper<PurchaseOrderItem>()
                        .eq(PurchaseOrderItem::getStoreId, id));
        if (orderItemCount > 0) {
            throw new BusinessException("该门店下存在采购订单，无法删除");
        }
        
        // 执行删除
        storeMapper.deleteById(id);
        log.info("[门店删除] 门店ID: {} 删除成功", id);
    }
}
