package com.supplychain.module.wms.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.wms.dto.WmsCostItemDTO;
import com.supplychain.module.wms.dto.WmsCostLogAggDTO;
import com.supplychain.module.wms.dto.WmsCostReportDTO;
import com.supplychain.module.wms.dto.WmsInventoryDTO;
import com.supplychain.module.wms.dto.WmsInventoryLogDTO;
import com.supplychain.module.wms.dto.WmsInventorySummaryDTO;
import com.supplychain.module.wms.entity.WmsInventory;
import com.supplychain.module.wms.entity.WmsInventoryLog;
import com.supplychain.module.wms.entity.WmsWarehouse;
import com.supplychain.module.wms.mapper.WmsInventoryLogMapper;
import com.supplychain.module.wms.mapper.WmsInventoryMapper;
import com.supplychain.module.wms.mapper.WmsWarehouseMapper;
import com.supplychain.module.wms.service.WmsInventoryService;
import com.supplychain.module.wms.support.WmsExpirySupport;
import com.supplychain.module.wms.support.WmsStoreNameSupport;
import com.supplychain.module.wms.vo.WmsCostReportQueryVO;
import com.supplychain.module.wms.vo.WmsInventoryLogQueryVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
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
    private final WmsWarehouseMapper warehouseMapper;
    private final WmsStoreNameSupport storeNameSupport;

    @Override
    public PageResult<WmsInventoryDTO> pageInventory(PageParam param, Long storeId, String keyword, String batchNo) {
        Page<WmsInventory> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<WmsInventory> wrapper = new LambdaQueryWrapper<WmsInventory>()
                .eq(storeId != null, WmsInventory::getStoreId, storeId)
                .orderByAsc(WmsInventory::getProductCode)
                .orderByAsc(WmsInventory::getId);
        if (keyword != null && !keyword.isBlank()) {
            wrapper.and(q -> q.like(WmsInventory::getProductName, keyword)
                    .or().like(WmsInventory::getProductCode, keyword));
        }
        if (batchNo != null && !batchNo.isBlank()) {
            wrapper.like(WmsInventory::getBatchNo, batchNo.trim());
        }

        Page<WmsInventory> result = inventoryMapper.selectPage(page, wrapper);
        Map<Long, String> storeNames = storeNameSupport.loadStoreNames(result.getRecords().stream()
                .map(WmsInventory::getStoreId).distinct().collect(Collectors.toList()));
        Map<Long, Integer> warnDays = loadExpiryWarnDays(result.getRecords());
        LocalDate today = LocalDate.now();
        List<WmsInventoryDTO> records = result.getRecords().stream()
                .map(item -> toInventoryDTO(item, storeNames, warnDays, today))
                .collect(Collectors.toList());
        return PageResult.of(records, result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    /**
     * 临期窗口按仓库配置，一次取整页涉及的仓库，避免逐行回查
     */
    private Map<Long, Integer> loadExpiryWarnDays(List<WmsInventory> rows) {
        List<Long> warehouseIds = rows.stream().map(WmsInventory::getWarehouseId)
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());
        if (warehouseIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return warehouseMapper.selectBatchIds(warehouseIds).stream()
                .collect(Collectors.toMap(WmsWarehouse::getId,
                        item -> item.getExpiryWarnDays() == null ? 0 : item.getExpiryWarnDays(),
                        (a, b) -> a));
    }

    @Override
    public WmsInventorySummaryDTO summary(Long storeId) {
        QueryWrapper<WmsInventory> wrapper = new QueryWrapper<>();
        // 库存行按批次拆分，商品数要去重，否则同商品多批次会被重复计数
        wrapper.select("COUNT(DISTINCT product_id) AS product_count");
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
        Map<Long, String> storeNames = storeNameSupport.loadStoreNames(result.getRecords().stream()
                .map(WmsInventoryLog::getStoreId).distinct().collect(Collectors.toList()));
        List<WmsInventoryLogDTO> records = result.getRecords().stream()
                .map(item -> toLogDTO(item, storeNames))
                .collect(Collectors.toList());
        return PageResult.of(records, result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    @Override
    public WmsCostReportDTO costReport(WmsCostReportQueryVO query) {
        if (query.getStartTime() != null && query.getEndTime() != null
                && query.getStartTime().isAfter(query.getEndTime())) {
            throw new BusinessException("WMS_COST_TIME_RANGE_INVALID", "开始时间不能晚于结束时间");
        }
        List<WmsCostLogAggDTO> aggs = inventoryLogMapper.selectCostAgg(
                query.getStoreId(), query.getStartTime(), query.getEndTime());
        Map<String, WmsCostLogAggDTO> aggMap = aggs.stream()
                .collect(Collectors.toMap(this::costKey, Function.identity(), (a, b) -> a));

        List<WmsInventory> inventories = inventoryMapper.selectList(new LambdaQueryWrapper<WmsInventory>()
                .eq(query.getStoreId() != null, WmsInventory::getStoreId, query.getStoreId())
                .orderByAsc(WmsInventory::getStoreId)
                .orderByAsc(WmsInventory::getProductCode)
                .orderByAsc(WmsInventory::getId));

        List<WmsCostItemDTO> items = new ArrayList<>();
        Set<String> covered = new HashSet<>();
        for (WmsInventory inventory : aggregateStock(inventories).values()) {
            String key = costKey(inventory.getStoreId(), inventory.getProductId());
            WmsCostLogAggDTO agg = aggMap.get(key);
            covered.add(key);
            // 无库存且期间无变动的商品不占报表行
            if (nvl(inventory.getQuantity()).signum() == 0 && agg == null) {
                continue;
            }
            items.add(toCostItem(inventory, agg));
        }
        // 期间内已清空库存的商品仍要保留成本流水
        for (WmsCostLogAggDTO agg : aggs) {
            if (!covered.contains(costKey(agg))) {
                items.add(toCostItem(null, agg));
            }
        }
        items.sort(Comparator.comparing(WmsCostItemDTO::getStoreId, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(WmsCostItemDTO::getProductCode, Comparator.nullsLast(Comparator.naturalOrder())));

        Map<Long, String> storeNames = storeNameSupport.loadStoreNames(items.stream()
                .map(WmsCostItemDTO::getStoreId).distinct().collect(Collectors.toList()));
        items.forEach(item -> item.setStoreName(storeNames.get(item.getStoreId())));

        WmsCostReportDTO report = new WmsCostReportDTO();
        report.setItems(items);
        report.setStockAmount(sumCost(items, WmsCostItemDTO::getAmount));
        report.setInboundCost(sumCost(items, WmsCostItemDTO::getInboundCost));
        report.setOutboundCost(sumCost(items, WmsCostItemDTO::getOutboundCost));
        report.setLossCost(sumCost(items, WmsCostItemDTO::getLossCost));
        report.setStocktakeLossCost(sumCost(items, WmsCostItemDTO::getStocktakeLossCost));
        report.setProfitCost(sumCost(items, WmsCostItemDTO::getProfitCost));
        return report;
    }

    /**
     * 成本报表按「门店 + 商品」出一行：库存行已按批次拆分，先汇总数量与金额再回算加权均价
     */
    private Map<String, WmsInventory> aggregateStock(List<WmsInventory> inventories) {
        Map<String, WmsInventory> rows = new LinkedHashMap<>();
        Map<String, BigDecimal> amounts = new HashMap<>();
        for (WmsInventory source : inventories) {
            String key = costKey(source.getStoreId(), source.getProductId());
            WmsInventory row = rows.get(key);
            if (row == null) {
                row = new WmsInventory();
                row.setStoreId(source.getStoreId());
                row.setProductId(source.getProductId());
                row.setProductCode(source.getProductCode());
                row.setProductName(source.getProductName());
                row.setUnit(source.getUnit());
                row.setQuantity(BigDecimal.ZERO);
                rows.put(key, row);
            }
            BigDecimal qty = nvl(source.getQuantity());
            row.setQuantity(nvl(row.getQuantity()).add(qty));
            amounts.merge(key, qty.multiply(nvl(source.getUnitCost())), BigDecimal::add);
        }
        rows.forEach((key, row) -> {
            BigDecimal qty = nvl(row.getQuantity());
            BigDecimal amount = amounts.getOrDefault(key, BigDecimal.ZERO);
            row.setUnitCost(qty.signum() == 0 ? BigDecimal.ZERO
                    : amount.divide(qty, 4, RoundingMode.HALF_UP));
        });
        return rows;
    }

    private WmsCostItemDTO toCostItem(WmsInventory inventory, WmsCostLogAggDTO agg) {
        WmsCostItemDTO item = new WmsCostItemDTO();
        item.setStoreId(inventory != null ? inventory.getStoreId() : agg.getStoreId());
        item.setProductId(inventory != null ? inventory.getProductId() : agg.getProductId());
        item.setProductCode(inventory != null ? inventory.getProductCode() : agg.getProductCode());
        item.setProductName(inventory != null ? inventory.getProductName() : agg.getProductName());
        item.setUnit(inventory != null ? inventory.getUnit() : agg.getUnit());

        BigDecimal quantity = inventory == null ? BigDecimal.ZERO : nvl(inventory.getQuantity());
        BigDecimal unitCost = inventory == null ? BigDecimal.ZERO : nvl(inventory.getUnitCost());
        item.setQuantity(quantity);
        item.setUnitCost(unitCost.setScale(4, RoundingMode.HALF_UP));
        item.setAmount(quantity.multiply(unitCost).setScale(2, RoundingMode.HALF_UP));

        item.setInboundQty(agg == null ? BigDecimal.ZERO : nvl(agg.getInboundQty()));
        item.setInboundCost(agg == null ? BigDecimal.ZERO : nvl(agg.getInboundCost()));
        item.setProfitQty(agg == null ? BigDecimal.ZERO : nvl(agg.getProfitQty()));
        item.setProfitCost(agg == null ? BigDecimal.ZERO : nvl(agg.getProfitCost()));
        item.setOutboundQty(agg == null ? BigDecimal.ZERO : nvl(agg.getOutboundQty()));
        item.setOutboundCost(agg == null ? BigDecimal.ZERO : nvl(agg.getOutboundCost()));
        item.setLossQty(agg == null ? BigDecimal.ZERO : nvl(agg.getLossQty()));
        item.setLossCost(agg == null ? BigDecimal.ZERO : nvl(agg.getLossCost()));
        item.setStocktakeLossQty(agg == null ? BigDecimal.ZERO : nvl(agg.getStocktakeLossQty()));
        item.setStocktakeLossCost(agg == null ? BigDecimal.ZERO : nvl(agg.getStocktakeLossCost()));
        return item;
    }

    private String costKey(WmsCostLogAggDTO agg) {
        return costKey(agg.getStoreId(), agg.getProductId());
    }

    private String costKey(Long storeId, Long productId) {
        return storeId + ":" + productId;
    }

    private static BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static BigDecimal sumCost(List<WmsCostItemDTO> items, Function<WmsCostItemDTO, BigDecimal> getter) {
        return items.stream().map(getter).map(WmsInventoryServiceImpl::nvl)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
    }

    private WmsInventoryDTO toInventoryDTO(WmsInventory source, Map<Long, String> storeNames,
                                           Map<Long, Integer> warnDays, LocalDate today) {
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
        dto.setBatchNo(source.getBatchNo());
        dto.setProductionDate(source.getProductionDate());
        dto.setExpiryDate(source.getExpiryDate());
        Integer daysToExpiry = WmsExpirySupport.daysToExpiry(source.getExpiryDate(), today);
        dto.setDaysToExpiry(daysToExpiry);
        dto.setExpiryStatus(WmsExpirySupport.status(daysToExpiry, warnDays.get(source.getWarehouseId())));
        dto.setSupplierId(source.getSupplierId());
        dto.setQuantity(source.getQuantity());
        dto.setLockedQty(source.getLockedQty());
        BigDecimal quantity = source.getQuantity() == null ? BigDecimal.ZERO : source.getQuantity();
        BigDecimal locked = source.getLockedQty() == null ? BigDecimal.ZERO : source.getLockedQty();
        BigDecimal unitCost = source.getUnitCost() == null ? BigDecimal.ZERO : source.getUnitCost();
        dto.setAvailableQty(source.getAvailableQty() != null ? source.getAvailableQty()
                : quantity.subtract(locked));
        dto.setUnitCost(unitCost);
        dto.setAmount(quantity.multiply(unitCost).setScale(2, RoundingMode.HALF_UP));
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
        dto.setBatchNo(source.getBatchNo());
        dto.setProductionDate(source.getProductionDate());
        dto.setExpiryDate(source.getExpiryDate());
        dto.setSupplierId(source.getSupplierId());
        dto.setChangeType(source.getChangeType());
        dto.setChangeQty(source.getChangeQty());
        dto.setBeforeQty(source.getBeforeQty());
        dto.setAfterQty(source.getAfterQty());
        dto.setUnitCost(source.getUnitCost());
        dto.setCostAmount(source.getCostAmount());
        dto.setSourceType(source.getSourceType());
        dto.setSourceNo(source.getSourceNo());
        dto.setOperatorName(source.getOperatorName());
        dto.setOperateTime(source.getOperateTime());
        dto.setRemark(source.getRemark());
        return dto;
    }
}
