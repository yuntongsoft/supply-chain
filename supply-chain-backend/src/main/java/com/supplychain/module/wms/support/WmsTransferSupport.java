package com.supplychain.module.wms.support;

import cn.hutool.core.util.IdUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.wms.dto.WmsInventoryMoveDTO;
import com.supplychain.module.wms.entity.WmsInboundItem;
import com.supplychain.module.wms.entity.WmsInboundOrder;
import com.supplychain.module.wms.entity.WmsInventory;
import com.supplychain.module.wms.entity.WmsOutboundItem;
import com.supplychain.module.wms.entity.WmsOutboundOrder;
import com.supplychain.module.wms.entity.WmsTransferItem;
import com.supplychain.module.wms.entity.WmsTransferOrder;
import com.supplychain.module.wms.mapper.WmsInboundItemMapper;
import com.supplychain.module.wms.mapper.WmsInboundOrderMapper;
import com.supplychain.module.wms.mapper.WmsInventoryMapper;
import com.supplychain.module.wms.mapper.WmsOutboundItemMapper;
import com.supplychain.module.wms.mapper.WmsOutboundOrderMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 调拨规则收口：调出扣减、调入在途入账、收货解锁与成对凭证生成
 * 库存数量只能通过 InventoryMovementSupport 变更，本类负责把调拨单翻译成两侧变动指令
 *
 * @author supply-chain
 * @since 2026-11-23
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WmsTransferSupport {

    /** 流水来源：本模块调拨单，source_id/source_no 都指向调拨单 */
    public static final String LOG_SOURCE_TYPE_TRANSFER = WmsSourceType.TRANSFER;

    /** 调拨单号前缀 */
    private static final String TRANSFER_NO_PREFIX = "TR";

    /** 成对凭证沿用与手工出库一致的前缀 */
    private static final String OUTBOUND_NO_PREFIX = "OB";
    private static final String INBOUND_NO_PREFIX = "IN";

    /** 本期可发起的调拨类型：0-门店配送与 2-调拨出库流程同构，均按门店间调拨处理 */
    private static final Set<String> INITIABLE_TYPES = Set.of(
            StatusEnum.WmsTransferType.STORE_DELIVERY.getValue(),
            StatusEnum.WmsTransferType.TRANSFER.getValue());

    private final WmsInventoryMapper inventoryMapper;
    private final WmsOutboundOrderMapper outboundOrderMapper;
    private final WmsOutboundItemMapper outboundItemMapper;
    private final WmsInboundOrderMapper inboundOrderMapper;
    private final WmsInboundItemMapper inboundItemMapper;
    private final InventoryMovementSupport inventoryMovementSupport;

    /**
     * 校验调拨类型在本期可发起
     */
    public void requireInitiable(String transferType) {
        if (transferType == null || !INITIABLE_TYPES.contains(transferType)) {
            throw new BusinessException("TRANSFER_TYPE_INVALID", "请选择调拨类型：门店配送或调拨出库");
        }
    }

    /**
     * 调拨单号
     */
    public String nextTransferNo() {
        return TRANSFER_NO_PREFIX + IdUtil.getSnowflakeNextIdStr();
    }

    /**
     * 调出仓库的可用量（在库减去在途占用），按批次汇总；登记时用于提示，审核时由扣减环节强校验
     */
    public BigDecimal availableQty(Long warehouseId, Long productId) {
        return inventoryMapper.selectList(new LambdaQueryWrapper<WmsInventory>()
                        .eq(WmsInventory::getWarehouseId, warehouseId)
                        .eq(WmsInventory::getProductId, productId))
                .stream()
                .map(inventory -> inventory.getAvailableQty() != null ? inventory.getAvailableQty()
                        : nvl(inventory.getQuantity()).subtract(nvl(inventory.getLockedQty())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * 审核通过入账：调出扣减、调入增加在途占用，并成对生成出库单与待收货入库单。
     * 商品按 ID 升序、同一商品按仓库 ID 升序加锁，避免交叉调拨互相等待形成死锁
     *
     * @param order        待审核调拨单，凭证号与关联 ID 在本方法内回填
     * @param items        调拨明细
     * @param operatorId   审核人ID
     * @param operatorName 审核人名称
     * @param now          审核时刻，库存生效时间与凭证时间一致
     */
    public void applyTransfer(WmsTransferOrder order, List<WmsTransferItem> items,
                              Long operatorId, String operatorName, LocalDateTime now) {
        List<WmsTransferItem> sorted = items.stream()
                .filter(item -> nvl(item.getTransferQty()).signum() > 0)
                .sorted(Comparator.comparing(WmsTransferItem::getProductId))
                .collect(Collectors.toList());
        if (sorted.isEmpty()) {
            throw new BusinessException("TRANSFER_ITEM_MISSING", "调拨单没有明细，不能审核通过");
        }

        boolean fromFirst = order.getFromWarehouseId().compareTo(order.getToWarehouseId()) <= 0;
        // 调入成本取调出仓的实际均价，让成本随货走；调出仓尚无成本时退回登记时的单价快照
        Map<Long, BigDecimal> fromCosts = loadUnitCosts(order.getFromWarehouseId(), sorted);
        for (WmsTransferItem item : sorted) {
            if (fromFirst) {
                moveOut(order, item, operatorId, operatorName, now);
                moveIn(order, item, fromCosts.get(item.getProductId()), operatorId, operatorName, now);
            } else {
                moveIn(order, item, fromCosts.get(item.getProductId()), operatorId, operatorName, now);
                moveOut(order, item, operatorId, operatorName, now);
            }
        }
        createVouchers(order, sorted, operatorId, operatorName, now);
    }

    /**
     * 调出仓各商品的当前单位成本：按批次数量加权平均，用于调入仓按成本价入账
     */
    private Map<Long, BigDecimal> loadUnitCosts(Long warehouseId, List<WmsTransferItem> items) {
        List<Long> productIds = items.stream()
                .map(WmsTransferItem::getProductId)
                .distinct()
                .collect(Collectors.toList());
        if (productIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, BigDecimal> qtyMap = new HashMap<>();
        Map<Long, BigDecimal> amountMap = new HashMap<>();
        for (WmsInventory inventory : inventoryMapper.selectList(new LambdaQueryWrapper<WmsInventory>()
                .eq(WmsInventory::getWarehouseId, warehouseId)
                .in(WmsInventory::getProductId, productIds))) {
            BigDecimal qty = nvl(inventory.getQuantity());
            BigDecimal cost = nvl(inventory.getUnitCost());
            if (qty.signum() <= 0 || cost.signum() <= 0) {
                continue;
            }
            qtyMap.merge(inventory.getProductId(), qty, BigDecimal::add);
            amountMap.merge(inventory.getProductId(), qty.multiply(cost), BigDecimal::add);
        }
        Map<Long, BigDecimal> result = new HashMap<>();
        qtyMap.forEach((productId, qty) -> result.put(productId,
                amountMap.get(productId).divide(qty, 4, RoundingMode.HALF_UP)));
        return result;
    }

    /**
     * 收货确认：释放在途占用，入库单转为已入库；库存数量不再变化
     *
     * @param order 待收货调拨单
     * @param items 调拨明细
     */
    public void releaseInTransit(WmsTransferOrder order, List<WmsTransferItem> items) {
        items.stream()
                .filter(item -> nvl(item.getTransferQty()).signum() > 0)
                .sorted(Comparator.comparing(WmsTransferItem::getProductId))
                .forEach(item -> inventoryMovementSupport.unlockInTransit(order.getToWarehouseId(),
                        item.getProductId(), item.getProductName(), item.getTransferQty()));
    }

    private void moveOut(WmsTransferOrder order, WmsTransferItem item, Long operatorId, String operatorName,
                         LocalDateTime now) {
        String changeType = StatusEnum.WmsChangeType.TRANSFER_OUT.getValue();
        inventoryMovementSupport.move(WmsInventoryMoveDTO.builder()
                .warehouseId(order.getFromWarehouseId())
                .storeId(order.getFromStoreId())
                .productId(item.getProductId())
                .productCode(item.getProductCode())
                .productName(item.getProductName())
                .specification(item.getSpecification())
                .unit(item.getUnit())
                .changeType(changeType)
                .changeQty(item.getTransferQty().negate())
                .sourceType(LOG_SOURCE_TYPE_TRANSFER)
                .sourceId(order.getId())
                .sourceNo(order.getTransferNo())
                .operatorId(operatorId)
                .operatorName(operatorName)
                .operateTime(now)
                .remark(StatusEnum.WmsChangeType.getLabel(changeType))
                .build());
    }

    private void moveIn(WmsTransferOrder order, WmsTransferItem item, BigDecimal unitCost,
                        Long operatorId, String operatorName, LocalDateTime now) {
        String changeType = StatusEnum.WmsChangeType.TRANSFER_IN.getValue();
        inventoryMovementSupport.move(WmsInventoryMoveDTO.builder()
                .warehouseId(order.getToWarehouseId())
                .storeId(order.getToStoreId())
                .productId(item.getProductId())
                .productCode(item.getProductCode())
                .productName(item.getProductName())
                .specification(item.getSpecification())
                .unit(item.getUnit())
                .changeType(changeType)
                .changeQty(item.getTransferQty())
                .unitCost(unitCost != null && unitCost.signum() > 0 ? unitCost : item.getUnitPrice())
                .sourceType(LOG_SOURCE_TYPE_TRANSFER)
                .sourceId(order.getId())
                .sourceNo(order.getTransferNo())
                .operatorId(operatorId)
                .operatorName(operatorName)
                .operateTime(now)
                .remark("调拨入库（在途）")
                .build());
        inventoryMovementSupport.lockInTransit(order.getToWarehouseId(), item.getProductId(),
                item.getProductName(), item.getTransferQty());
    }

    /**
     * 成对凭证：出库单直接置为已出库（库存已在本事务扣减），入库单置为待收货（数量已入账、在途占用）
     */
    private void createVouchers(WmsTransferOrder order, List<WmsTransferItem> items,
                                Long operatorId, String operatorName, LocalDateTime now) {
        WmsOutboundOrder outbound = new WmsOutboundOrder();
        outbound.setOutboundNo(OUTBOUND_NO_PREFIX + IdUtil.getSnowflakeNextIdStr());
        outbound.setWarehouseId(order.getFromWarehouseId());
        outbound.setStoreId(order.getFromStoreId());
        outbound.setOutboundType(order.getTransferType());
        outbound.setSourceType(LOG_SOURCE_TYPE_TRANSFER);
        outbound.setSourceNo(order.getTransferNo());
        outbound.setTotalQty(order.getTotalQty());
        outbound.setTotalAmount(order.getTotalAmount());
        outbound.setOutboundTime(now);
        outbound.setStatus(StatusEnum.WmsOutboundStatus.OUTBOUND.getValue());
        outbound.setOperatorId(order.getOperatorId());
        outbound.setOperatorName(order.getOperatorName());
        outbound.setAuditId(operatorId);
        outbound.setAuditName(operatorName);
        outbound.setAuditTime(now);
        outbound.setAuditRemark("调拨审核自动生成");
        outbound.setRemark("门店调拨出库");
        outboundOrderMapper.insert(outbound);

        for (WmsTransferItem item : items) {
            WmsOutboundItem outboundItem = new WmsOutboundItem();
            outboundItem.setOutboundId(outbound.getId());
            outboundItem.setProductId(item.getProductId());
            outboundItem.setProductCode(item.getProductCode());
            outboundItem.setProductName(item.getProductName());
            outboundItem.setSpecification(item.getSpecification());
            outboundItem.setUnit(item.getUnit());
            outboundItem.setOutboundQty(item.getTransferQty());
            outboundItem.setUnitPrice(item.getUnitPrice());
            outboundItem.setAmount(item.getAmount());
            outboundItem.setRemark(item.getRemark());
            outboundItemMapper.insert(outboundItem);
        }

        WmsInboundOrder inbound = new WmsInboundOrder();
        inbound.setInboundNo(INBOUND_NO_PREFIX + IdUtil.getSnowflakeNextIdStr());
        inbound.setWarehouseId(order.getToWarehouseId());
        inbound.setStoreId(order.getToStoreId());
        inbound.setInboundType(StatusEnum.WmsInboundType.TRANSFER.getValue());
        inbound.setSourceType(LOG_SOURCE_TYPE_TRANSFER);
        inbound.setSourceId(order.getId());
        inbound.setSourceNo(order.getTransferNo());
        inbound.setTotalQty(order.getTotalQty());
        inbound.setTotalAmount(order.getTotalAmount());
        inbound.setStatus(StatusEnum.WmsInboundStatus.PENDING_RECEIPT.getValue());
        inbound.setOperatorId(operatorId);
        inbound.setOperatorName(operatorName);
        inbound.setRemark("门店调拨待收货");
        inboundOrderMapper.insert(inbound);

        for (WmsTransferItem item : items) {
            WmsInboundItem inboundItem = new WmsInboundItem();
            inboundItem.setInboundId(inbound.getId());
            inboundItem.setProductId(item.getProductId());
            inboundItem.setProductCode(item.getProductCode());
            inboundItem.setProductName(item.getProductName());
            inboundItem.setSpecification(item.getSpecification());
            inboundItem.setUnit(item.getUnit());
            inboundItem.setExpectedQty(item.getTransferQty());
            inboundItem.setReceivedQty(item.getTransferQty());
            inboundItem.setQualifiedQty(item.getTransferQty());
            inboundItem.setDamagedQty(BigDecimal.ZERO);
            inboundItem.setShortageQty(BigDecimal.ZERO);
            inboundItem.setUnitPrice(item.getUnitPrice());
            inboundItem.setAmount(item.getAmount());
            inboundItem.setRemark(item.getRemark());
            inboundItemMapper.insert(inboundItem);
        }

        order.setOutboundId(outbound.getId());
        order.setOutboundNo(outbound.getOutboundNo());
        order.setInboundId(inbound.getId());
        order.setInboundNo(inbound.getInboundNo());
    }

    private BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
