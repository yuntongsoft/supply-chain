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
import com.supplychain.module.store.entity.ReceivingRecord;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.entity.StoreAccount;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.purchase.mapper.PurchaseRequestMapper;
import com.supplychain.module.store.mapper.ReceivingRecordMapper;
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
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 门店 Service 实现
 *
 * @author supply-chain
 * @since 2026-06-15
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StoreServiceImpl implements StoreService {

    /** 门店 Mapper，负责门店档案的增删改查 */
    private final StoreMapper storeMapper;
    /** 要货单 Mapper，用于统计门店本月要货数及删除前的关联校验 */
    private final PurchaseRequestMapper purchaseRequestMapper;
    /** 采购单明细 Mapper，按门店维度统计收货次数与采购金额 */
    private final PurchaseOrderItemMapper purchaseOrderItemMapper;
    /** 采购单 Mapper，门店统计时预留使用 */
    private final PurchaseOrderMapper purchaseOrderMapper;
    /** 门店账号 Mapper，用于统计账号数量及删除前的关联校验 */
    private final StoreAccountMapper storeAccountMapper;
    /** 收货记录 Mapper，用于按收货时间统计本月采购金额 */
    private final ReceivingRecordMapper receivingRecordMapper;

    /**
     * 分页查询门店，支持名称模糊、区域、等级与状态过滤，按创建时间倒序，
     * 并回填各门店本月要货数。
     *
     * @param param 分页参数
     * @param keyword 门店名称关键词，模糊匹配
     * @param region 所属区域
     * @param level 门店等级
     * @param status 门店状态，为空时不过滤
     * @return 门店分页结果
     */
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

    /**
     * 查询门店详情，并回填本月要货数
     *
     * @param id 门店 ID
     * @return 门店信息，不存在时返回 null
     */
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

    /**
     * 新增门店档案
     *
     * @param store 门店信息
     */
    @Override
    public void save(Store store) {
        storeMapper.insert(store);
    }

    /**
     * 按主键更新门店档案，仅更新非空字段
     *
     * @param store 门店信息，需携带 ID
     */
    @Override
    public void update(Store store) {
        storeMapper.updateById(store);
    }

    /**
     * 切换门店启用状态
     *
     * @param id 门店 ID
     * @param status 状态值，取 StatusEnum.CommontStatus，ENABLED 为启用、DISABLED 为禁用
     */
    @Override
    public void updateStatus(Long id, String status) {
        if (!StatusEnum.CommontStatus.ENABLED.getValue().equals(status)
                && !StatusEnum.CommontStatus.DISABLED.getValue().equals(status)) {
            throw new BusinessException("状态值不合法");
        }
        Store store = new Store();
        store.setId(id);
        store.setStatus(status);
        storeMapper.updateById(store);
    }

    /**
     * 统计门店的要货单总数、收货次数、累计采购金额（按已收货明细的单价×数量汇总）与账号数量
     *
     * @param storeId 门店 ID
     * @return 门店统计结果
     */
    @Override
    public StoreStatisticsDTO getStatistics(Long storeId) {
        log.info("[门店统计] 查询门店ID: {} 的统计数据", storeId);
        
        // 1. 要货单总数
        long requestCount = purchaseRequestMapper.selectCount(
                new LambdaQueryWrapper<PurchaseRequest>()
                        .eq(PurchaseRequest::getStoreId, storeId));

        // 2. 收货次数 & 累计采购金额：按门店明细级别统计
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
    BigDecimal totalPurchaseAmount = sumItemAmount(receivedItems);

    // 本月采购金额：以收货记录的收货时间归属月份，只统计实在收货的单据
    LocalDateTime monthStart = LocalDate.now().withDayOfMonth(1).atStartOfDay();
    List<ReceivingRecord> monthRecords = receivingRecordMapper.selectList(
            new LambdaQueryWrapper<ReceivingRecord>()
                    .eq(ReceivingRecord::getStoreId, storeId)
                    .ge(ReceivingRecord::getReceivingTime, monthStart));
    Set<Long> monthOrderIds = monthRecords.stream()
            .filter(record -> !Integer.valueOf(1).equals(record.getAbnormalPlaceholder()))
            .map(ReceivingRecord::getOrderId)
            .collect(Collectors.toSet());
    BigDecimal monthlyPurchaseAmount = sumItemAmount(receivedItems.stream()
            .filter(item -> monthOrderIds.contains(item.getOrderId()))
            .collect(Collectors.toList()));

        // 4. 账号数量
        long accountCount = storeAccountMapper.selectCount(
                new LambdaQueryWrapper<StoreAccount>()
                        .eq(StoreAccount::getStoreId, storeId));

        return StoreStatisticsDTO.builder()
                .totalRequests((int) requestCount)
                .pendingRequests(0)
                .totalOrders(receiveCount)
                .pendingOrders(0)
                .monthlyPurchaseAmount(monthlyPurchaseAmount)
                .totalPurchaseAmount(totalPurchaseAmount)
                .totalReceived(receiveCount)
                .accountCount((int) accountCount)
                .build();
    }

    /**
     * 按明细单价×数量汇总金额，单价或数量缺失的行不计入
     */
    private BigDecimal sumItemAmount(List<PurchaseOrderItem> items) {
        return items.stream()
                .filter(item -> item.getUnitPrice() != null && item.getQuantity() != null)
                .map(item -> item.getUnitPrice().multiply(item.getQuantity()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * 删除门店，存在关联账号、要货单或采购明细时拒绝删除
     *
     * @param id 门店 ID
     */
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
