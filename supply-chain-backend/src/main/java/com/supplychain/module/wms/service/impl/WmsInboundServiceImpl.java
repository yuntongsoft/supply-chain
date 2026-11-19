package com.supplychain.module.wms.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.mapper.StoreMapper;
import com.supplychain.module.wms.dto.WmsInboundItemDTO;
import com.supplychain.module.wms.dto.WmsInboundOrderDTO;
import com.supplychain.module.wms.entity.WmsInboundItem;
import com.supplychain.module.wms.entity.WmsInboundOrder;
import com.supplychain.module.wms.mapper.WmsInboundItemMapper;
import com.supplychain.module.wms.mapper.WmsInboundOrderMapper;
import com.supplychain.module.wms.service.WmsInboundService;
import com.supplychain.module.wms.vo.WmsInboundQueryVO;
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
 * 入库单查询 Service 实现
 *
 * @author supply-chain
 * @since 2026-11-18
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WmsInboundServiceImpl implements WmsInboundService {

    private final WmsInboundOrderMapper inboundOrderMapper;
    private final WmsInboundItemMapper inboundItemMapper;
    private final StoreMapper storeMapper;

    @Override
    public PageResult<WmsInboundOrderDTO> pageInbound(PageParam param, WmsInboundQueryVO query) {
        Page<WmsInboundOrder> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<WmsInboundOrder> wrapper = new LambdaQueryWrapper<WmsInboundOrder>()
                .eq(query.getStoreId() != null, WmsInboundOrder::getStoreId, query.getStoreId())
                .eq(hasText(query.getInboundType()), WmsInboundOrder::getInboundType, query.getInboundType())
                .eq(hasText(query.getStatus()), WmsInboundOrder::getStatus, query.getStatus())
                .ge(query.getStartTime() != null, WmsInboundOrder::getInboundTime, query.getStartTime())
                .le(query.getEndTime() != null, WmsInboundOrder::getInboundTime, query.getEndTime())
                .orderByDesc(WmsInboundOrder::getInboundTime)
                .orderByDesc(WmsInboundOrder::getId);
        if (hasText(query.getKeyword())) {
            String keyword = query.getKeyword().trim();
            wrapper.and(q -> q.like(WmsInboundOrder::getInboundNo, keyword)
                    .or().like(WmsInboundOrder::getSourceNo, keyword));
        }

        Page<WmsInboundOrder> result = inboundOrderMapper.selectPage(page, wrapper);
        Map<Long, String> storeNames = loadStoreNames(result.getRecords().stream()
                .map(WmsInboundOrder::getStoreId).distinct().collect(Collectors.toList()));
        List<WmsInboundOrderDTO> records = result.getRecords().stream()
                .map(order -> toDTO(order, storeNames, Collections.emptyList()))
                .collect(Collectors.toList());
        return PageResult.of(records, result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    @Override
    public WmsInboundOrderDTO detail(Long id, Long storeId) {
        WmsInboundOrder order = inboundOrderMapper.selectById(id);
        if (order == null) {
            throw new BusinessException("INBOUND_NOT_FOUND", "入库单不存在");
        }
        if (storeId != null && !storeId.equals(order.getStoreId())) {
            throw new BusinessException("FORBIDDEN", "无权查看该入库单");
        }
        List<WmsInboundItem> items = inboundItemMapper.selectList(new LambdaQueryWrapper<WmsInboundItem>()
                .eq(WmsInboundItem::getInboundId, id)
                .orderByAsc(WmsInboundItem::getId));
        Map<Long, String> storeNames = loadStoreNames(Collections.singletonList(order.getStoreId()));
        return toDTO(order, storeNames, items);
    }

    private Map<Long, String> loadStoreNames(List<Long> storeIds) {
        List<Long> ids = storeIds.stream().filter(sid -> sid != null).distinct().collect(Collectors.toList());
        if (ids.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, String> nameMap = new HashMap<>();
        for (Store store : storeMapper.selectBatchIds(ids)) {
            nameMap.put(store.getId(), store.getStoreName());
        }
        return nameMap;
    }

    private WmsInboundOrderDTO toDTO(WmsInboundOrder order, Map<Long, String> storeNames, List<WmsInboundItem> items) {
        WmsInboundOrderDTO dto = new WmsInboundOrderDTO();
        dto.setId(order.getId());
        dto.setInboundNo(order.getInboundNo());
        dto.setWarehouseId(order.getWarehouseId());
        dto.setStoreId(order.getStoreId());
        dto.setStoreName(storeNames.get(order.getStoreId()));
        dto.setInboundType(order.getInboundType());
        dto.setSourceType(order.getSourceType());
        dto.setSourceNo(order.getSourceNo());
        dto.setOrderId(order.getOrderId());
        dto.setSupplierName(order.getSupplierName());
        dto.setTotalQty(order.getTotalQty());
        dto.setTotalAmount(order.getTotalAmount());
        dto.setInboundTime(order.getInboundTime());
        dto.setStatus(order.getStatus());
        dto.setOperatorName(order.getOperatorName());
        dto.setRemark(order.getRemark());
        dto.setItems(items.stream().map(this::toItemDTO).collect(Collectors.toList()));
        return dto;
    }

    private WmsInboundItemDTO toItemDTO(WmsInboundItem source) {
        WmsInboundItemDTO dto = new WmsInboundItemDTO();
        dto.setId(source.getId());
        dto.setProductId(source.getProductId());
        dto.setProductCode(source.getProductCode());
        dto.setProductName(source.getProductName());
        dto.setSpecification(source.getSpecification());
        dto.setUnit(source.getUnit());
        dto.setExpectedQty(source.getExpectedQty());
        dto.setReceivedQty(source.getReceivedQty());
        dto.setQualifiedQty(source.getQualifiedQty());
        dto.setDamagedQty(source.getDamagedQty());
        dto.setShortageQty(source.getShortageQty());
        dto.setUnitPrice(source.getUnitPrice());
        dto.setAmount(source.getAmount() == null ? BigDecimal.ZERO : source.getAmount());
        dto.setRemark(source.getRemark());
        return dto;
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
