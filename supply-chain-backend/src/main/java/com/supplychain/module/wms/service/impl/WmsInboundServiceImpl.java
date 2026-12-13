package com.supplychain.module.wms.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.LoginUserUtil;
import com.supplychain.module.wms.dto.WmsInboundItemDTO;
import com.supplychain.module.wms.dto.WmsInboundOrderDTO;
import com.supplychain.module.wms.entity.WmsInboundItem;
import com.supplychain.module.wms.entity.WmsInboundOrder;
import com.supplychain.module.wms.mapper.WmsInboundItemMapper;
import com.supplychain.module.wms.mapper.WmsInboundOrderMapper;
import com.supplychain.module.wms.service.WmsInboundService;
import com.supplychain.module.wms.support.WmsInboundSupport;
import com.supplychain.module.wms.support.WmsSourceType;
import com.supplychain.module.wms.support.WmsStoreNameSupport;
import com.supplychain.module.wms.vo.WmsInboundQueryVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collections;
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
    private final WmsInboundSupport inboundSupport;
    private final WmsStoreNameSupport storeNameSupport;

    @Override
    public PageResult<WmsInboundOrderDTO> pageInbound(PageParam param, WmsInboundQueryVO query) {
        Page<WmsInboundOrder> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<WmsInboundOrder> wrapper = new LambdaQueryWrapper<WmsInboundOrder>()
                .eq(query.getStoreId() != null, WmsInboundOrder::getStoreId, query.getStoreId())
                .eq(hasText(query.getInboundType()), WmsInboundOrder::getInboundType, query.getInboundType())
                .eq(hasText(query.getStatus()), WmsInboundOrder::getStatus, query.getStatus())
                // 调拨入库待收货时没有入库时间，时间筛选落到创建时间，否则在途单查不出来
                .apply(query.getStartTime() != null, "IFNULL(inbound_time, create_time) >= {0}", query.getStartTime())
                .apply(query.getEndTime() != null, "IFNULL(inbound_time, create_time) <= {0}", query.getEndTime())
                .orderByDesc(WmsInboundOrder::getCreateTime)
                .orderByDesc(WmsInboundOrder::getId);
        if (hasText(query.getKeyword())) {
            String keyword = query.getKeyword().trim();
            wrapper.and(q -> q.like(WmsInboundOrder::getInboundNo, keyword)
                    .or().like(WmsInboundOrder::getSourceNo, keyword));
        }

        Page<WmsInboundOrder> result = inboundOrderMapper.selectPage(page, wrapper);
        Map<Long, String> storeNames = storeNameSupport.loadStoreNames(result.getRecords().stream()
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
        Map<Long, String> storeNames = storeNameSupport.loadStoreNames(Collections.singletonList(order.getStoreId()));
        return toDTO(order, storeNames, items);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cancel(Long id) {
        WmsInboundOrder order = inboundOrderMapper.selectByIdForUpdate(id);
        if (order == null) {
            throw new BusinessException("INBOUND_NOT_FOUND", "入库单不存在");
        }
        if (StatusEnum.WmsInboundStatus.CANCELLED.getValue().equals(order.getStatus())) {
            throw new BusinessException("INVALID_STATUS", "该入库单已作废，请刷新后查看");
        }
        if (StatusEnum.WmsInboundStatus.PENDING_RECEIPT.getValue().equals(order.getStatus())) {
            throw new BusinessException("INVALID_STATUS", "调拨入库待收货，请到调拨单确认收货，差异走盘点处理");
        }
        if (!StatusEnum.WmsInboundStatus.RECEIVED.getValue().equals(order.getStatus())) {
            throw new BusinessException("INVALID_STATUS", "只有已入库的入库单可以作废");
        }
        if (WmsSourceType.TRANSFER.equals(order.getSourceType())) {
            throw new BusinessException("INBOUND_TRANSFER_LOCKED", "调拨入库随调拨单入账，不支持单据作废，差异走盘点处理");
        }

        List<WmsInboundItem> items = inboundItemMapper.selectList(new LambdaQueryWrapper<WmsInboundItem>()
                .eq(WmsInboundItem::getInboundId, id)
                .orderByAsc(WmsInboundItem::getProductId));
        if (items.isEmpty()) {
            throw new BusinessException("INBOUND_ITEM_MISSING", "入库单没有明细，不能作废冲销");
        }

        LocalDateTime now = LocalDateTime.now();
        Long operatorId = LoginUserUtil.getOperatorId();
        String operatorName = LoginUserUtil.getOperatorName();
        inboundSupport.reverse(order, items, operatorId, operatorName, now);

        int rows = inboundOrderMapper.update(null, new LambdaUpdateWrapper<WmsInboundOrder>()
                .eq(WmsInboundOrder::getId, id)
                .eq(WmsInboundOrder::getStatus, StatusEnum.WmsInboundStatus.RECEIVED.getValue())
                .set(WmsInboundOrder::getStatus, StatusEnum.WmsInboundStatus.CANCELLED.getValue())
                .set(WmsInboundOrder::getUpdateTime, now));
        if (rows == 0) {
            throw new BusinessException("INVALID_STATUS", "入库单状态已变更，作废未生效");
        }
        log.info("[入库作废] inboundNo: {}, storeId: {}, operator: {}",
                order.getInboundNo(), order.getStoreId(), operatorName);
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
        dto.setCreateTime(order.getCreateTime());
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
        dto.setBatchNo(source.getBatchNo());
        dto.setProductionDate(source.getProductionDate());
        dto.setExpiryDate(source.getExpiryDate());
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
