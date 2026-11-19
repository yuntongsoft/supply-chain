package com.supplychain.module.wms.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.mapper.StoreMapper;
import com.supplychain.module.wms.dto.WmsInventoryDTO;
import com.supplychain.module.wms.dto.WmsInventoryLogDTO;
import com.supplychain.module.wms.dto.WmsInventorySummaryDTO;
import com.supplychain.module.wms.entity.WmsInventory;
import com.supplychain.module.wms.entity.WmsInventoryLog;
import com.supplychain.module.wms.mapper.WmsInventoryLogMapper;
import com.supplychain.module.wms.mapper.WmsInventoryMapper;
import com.supplychain.module.wms.service.WmsInventoryService;
import com.supplychain.module.wms.vo.WmsInventoryLogQueryVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 库存查询 Service 实现
 *
 * @author supply-chain
 * @since 2026-11-18
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WmsInventoryServiceImpl implements WmsInventoryService {

    private final WmsInventoryMapper inventoryMapper;
    private final WmsInventoryLogMapper inventoryLogMapper;
    private final StoreMapper storeMapper;

    @Override
    public PageResult<WmsInventoryDTO> pageInventory(PageParam param, Long storeId, String keyword) {
        Page<WmsInventory> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<WmsInventory> wrapper = new LambdaQueryWrapper<WmsInventory>()
                .eq(storeId != null, WmsInventory::getStoreId, storeId)
                .orderByAsc(WmsInventory::getProductCode)
                .orderByAsc(WmsInventory::getId);
        if (keyword != null && !keyword.isBlank()) {
            wrapper.and(q -> q.like(WmsInventory::getProductName, keyword)
                    .or().like(WmsInventory::getProductCode, keyword));
        }

        Page<WmsInventory> result = inventoryMapper.selectPage(page, wrapper);
        Map<Long, String> storeNames = loadStoreNames(result.getRecords().stream()
                .map(WmsInventory::getStoreId).distinct().collect(Collectors.toList()));
        List<WmsInventoryDTO> records = result.getRecords().stream()
                .map(item -> toInventoryDTO(item, storeNames))
                .collect(Collectors.toList());
        return PageResult.of(records, result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    @Override
    public WmsInventorySummaryDTO summary(Long storeId) {
        QueryWrapper<WmsInventory> wrapper = new QueryWrapper<>();
        wrapper.select("COUNT(*) AS product_count");
        wrapper.eq(storeId != null, "store_id", storeId);
        Map<String, Object> row = inventoryMapper.selectMaps(wrapper).stream()
                .findFirst().orElse(Collections.emptyMap());

        WmsInventorySummaryDTO summary = new WmsInventorySummaryDTO();
        Object productCount = row.get("product_count");
        summary.setProductCount(productCount == null ? 0 : ((Number) productCount).intValue());
        return summary;
    }

    @Override
    public PageResult<WmsInventoryLogDTO> pageLogs(PageParam param, WmsInventoryLogQueryVO query) {
        Page<WmsInventoryLog> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<WmsInventoryLog> wrapper = new LambdaQueryWrapper<WmsInventoryLog>()
                .eq(query.getStoreId() != null, WmsInventoryLog::getStoreId, query.getStoreId())
                .eq(query.getProductId() != null, WmsInventoryLog::getProductId, query.getProductId())
                .eq(query.getChangeType() != null && !query.getChangeType().isBlank(),
                        WmsInventoryLog::getChangeType, query.getChangeType())
                .ge(query.getStartTime() != null, WmsInventoryLog::getOperateTime, query.getStartTime())
                .le(query.getEndTime() != null, WmsInventoryLog::getOperateTime, query.getEndTime())
                .orderByDesc(WmsInventoryLog::getOperateTime)
                .orderByDesc(WmsInventoryLog::getId);

        Page<WmsInventoryLog> result = inventoryLogMapper.selectPage(page, wrapper);
        Map<Long, String> storeNames = loadStoreNames(result.getRecords().stream()
                .map(WmsInventoryLog::getStoreId).distinct().collect(Collectors.toList()));
        List<WmsInventoryLogDTO> records = result.getRecords().stream()
                .map(item -> toLogDTO(item, storeNames))
                .collect(Collectors.toList());
        return PageResult.of(records, result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    /**
     * 批量取门店名称，管理端跨门店查询时才需要
     */
    private Map<Long, String> loadStoreNames(List<Long> storeIds) {
        List<Long> ids = storeIds.stream().filter(id -> id != null).collect(Collectors.toList());
        if (ids.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, String> nameMap = new HashMap<>();
        for (Store store : storeMapper.selectBatchIds(ids)) {
            nameMap.put(store.getId(), store.getStoreName());
        }
        return nameMap;
    }

    private WmsInventoryDTO toInventoryDTO(WmsInventory source, Map<Long, String> storeNames) {
        WmsInventoryDTO dto = new WmsInventoryDTO();
        dto.setId(source.getId());
        dto.setWarehouseId(source.getWarehouseId());
        dto.setStoreId(source.getStoreId());
        dto.setStoreName(storeNames.get(source.getStoreId()));
        dto.setProductId(source.getProductId());
        dto.setProductCode(source.getProductCode());
        dto.setProductName(source.getProductName());
        dto.setSpecification(source.getSpecification());
        dto.setUnit(source.getUnit());
        dto.setQuantity(source.getQuantity());
        dto.setLockedQty(source.getLockedQty());
        BigDecimal quantity = source.getQuantity() == null ? BigDecimal.ZERO : source.getQuantity();
        BigDecimal locked = source.getLockedQty() == null ? BigDecimal.ZERO : source.getLockedQty();
        dto.setAvailableQty(quantity.subtract(locked));
        dto.setUpdateTime(source.getUpdateTime());
        return dto;
    }

    private WmsInventoryLogDTO toLogDTO(WmsInventoryLog source, Map<Long, String> storeNames) {
        WmsInventoryLogDTO dto = new WmsInventoryLogDTO();
        dto.setId(source.getId());
        dto.setWarehouseId(source.getWarehouseId());
        dto.setStoreId(source.getStoreId());
        dto.setStoreName(storeNames.get(source.getStoreId()));
        dto.setProductId(source.getProductId());
        dto.setProductCode(source.getProductCode());
        dto.setProductName(source.getProductName());
        dto.setUnit(source.getUnit());
        dto.setChangeType(source.getChangeType());
        dto.setChangeQty(source.getChangeQty());
        dto.setBeforeQty(source.getBeforeQty());
        dto.setAfterQty(source.getAfterQty());
        dto.setSourceType(source.getSourceType());
        dto.setSourceNo(source.getSourceNo());
        dto.setOperatorName(source.getOperatorName());
        dto.setOperateTime(source.getOperateTime());
        dto.setRemark(source.getRemark());
        return dto;
    }
}
