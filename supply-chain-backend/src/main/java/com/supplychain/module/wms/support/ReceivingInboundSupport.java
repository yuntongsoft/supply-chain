package com.supplychain.module.wms.support;

import cn.hutool.core.util.IdUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.util.DecimalScale;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.store.entity.ReceivingItem;
import com.supplychain.module.store.entity.ReceivingRecord;
import com.supplychain.module.wms.dto.WmsInventoryMoveDTO;
import com.supplychain.module.wms.entity.WmsInboundItem;
import com.supplychain.module.wms.entity.WmsInboundOrder;
import com.supplychain.module.wms.entity.WmsWarehouse;
import com.supplychain.module.wms.mapper.WmsInboundItemMapper;
import com.supplychain.module.wms.mapper.WmsInboundOrderMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 收货入库单生成：门店确认收货后按「实收-破损」建入库单并加库存
 *
 * @author supply-chain
 * @since 2026-11-18
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReceivingInboundSupport {

    /** 入库单号前缀 */
    private static final String INBOUND_NO_PREFIX = "IN";

    /** 入库单来源：门店收货记录 */
    public static final String SOURCE_TYPE_RECEIVING = "receiving_record";

    private final WmsInboundOrderMapper inboundOrderMapper;
    private final WmsInboundItemMapper inboundItemMapper;
    private final StoreWarehouseSupport storeWarehouseSupport;
    private final InventoryMovementSupport inventoryMovementSupport;

    /**
     * 按收货记录生成入库单并增加库存，同一收货记录只会生成一张
     *
     * @param record       收货记录
     * @param items        收货明细
     * @param order        采购单
     * @param orderItemMap 采购单明细，按 ID 索引，提供应收数量与采购单价
     * @return 入库单，已存在时返回原单
     */
    public WmsInboundOrder createFromReceiving(ReceivingRecord record, List<ReceivingItem> items,
                                               PurchaseOrder order, Map<Long, PurchaseOrderItem> orderItemMap) {
        if (record == null || items == null || items.isEmpty()) {
            return null;
        }
        WmsInboundOrder existing = inboundOrderMapper.selectOne(new LambdaQueryWrapper<WmsInboundOrder>()
                .eq(WmsInboundOrder::getSourceType, SOURCE_TYPE_RECEIVING)
                .eq(WmsInboundOrder::getSourceId, record.getId()));
        if (existing != null) {
            return existing;
        }

        WmsWarehouse warehouse = storeWarehouseSupport.ensureWarehouse(record.getStoreId());

        WmsInboundOrder inbound = new WmsInboundOrder();
        inbound.setInboundNo(INBOUND_NO_PREFIX + IdUtil.getSnowflakeNextIdStr());
        inbound.setWarehouseId(warehouse.getId());
        inbound.setStoreId(record.getStoreId());
        inbound.setInboundType(StatusEnum.WmsInboundType.PURCHASE.getValue());
        inbound.setSourceType(SOURCE_TYPE_RECEIVING);
        inbound.setSourceId(record.getId());
        inbound.setSourceNo(order != null ? order.getOrderNo() : "");
        inbound.setOrderId(order != null ? order.getId() : null);
        inbound.setSupplierId(order != null ? order.getSupplierId() : null);
        inbound.setSupplierName(order != null ? order.getSupplierName() : "");
        inbound.setInboundTime(record.getReceivingTime());
        inbound.setStatus(StatusEnum.WmsInboundStatus.RECEIVED.getValue());
        inbound.setOperatorId(record.getOperatorId());
        inbound.setOperatorName(record.getOperatorName());
        inbound.setRemark(record.getRemark());
        inbound.setTotalQty(BigDecimal.ZERO);
        inbound.setTotalAmount(BigDecimal.ZERO);
        try {
            inboundOrderMapper.insert(inbound);
        } catch (DuplicateKeyException e) {
            // 唯一索引 uk_inbound_source 兜底并发重复收货
            WmsInboundOrder concurrent = inboundOrderMapper.selectOne(new LambdaQueryWrapper<WmsInboundOrder>()
                    .eq(WmsInboundOrder::getSourceType, SOURCE_TYPE_RECEIVING)
                    .eq(WmsInboundOrder::getSourceId, record.getId()));
            log.warn("[收货入库] 入库单已存在，跳过重复入库, receivingId: {}, inboundNo: {}",
                    record.getId(), concurrent != null ? concurrent.getInboundNo() : null);
            return concurrent;
        }

        BigDecimal totalQty = BigDecimal.ZERO;
        BigDecimal totalAmount = BigDecimal.ZERO;
        for (ReceivingItem receivingItem : items) {
            PurchaseOrderItem orderItem = orderItemMap == null ? null : orderItemMap.get(receivingItem.getOrderItemId());
            BigDecimal actual = nvl(receivingItem.getActualQuantity());
            BigDecimal damaged = nvl(receivingItem.getDamagedQuantity());
            // 破损品不进可用库存，只落 damaged_qty 供索赔与异常统计
            BigDecimal qualified = actual.subtract(damaged).max(BigDecimal.ZERO);
            BigDecimal unitPrice = orderItem != null ? nvl(orderItem.getUnitPrice()) : BigDecimal.ZERO;
            BigDecimal amount = DecimalScale.subtotal(unitPrice, qualified);

            WmsInboundItem inboundItem = new WmsInboundItem();
            inboundItem.setInboundId(inbound.getId());
            inboundItem.setReceivingItemId(receivingItem.getId());
            inboundItem.setOrderItemId(receivingItem.getOrderItemId());
            inboundItem.setProductId(receivingItem.getProductId());
            inboundItem.setProductCode(receivingItem.getProductCode());
            inboundItem.setProductName(receivingItem.getProductName());
            inboundItem.setSpecification(receivingItem.getSpecification());
            inboundItem.setUnit(receivingItem.getUnit());
            inboundItem.setExpectedQty(nvl(receivingItem.getOrderedQuantity()));
            inboundItem.setReceivedQty(actual);
            inboundItem.setQualifiedQty(qualified);
            inboundItem.setDamagedQty(damaged);
            inboundItem.setShortageQty(nvl(receivingItem.getShortageQuantity()));
            inboundItem.setUnitPrice(orderItem != null ? orderItem.getUnitPrice() : null);
            inboundItem.setAmount(amount);
            inboundItem.setRemark(receivingItem.getRemark());
            inboundItemMapper.insert(inboundItem);

            totalQty = totalQty.add(qualified);
            totalAmount = totalAmount.add(amount);

            if (qualified.signum() > 0) {
                inventoryMovementSupport.move(WmsInventoryMoveDTO.builder()
                        .warehouseId(warehouse.getId())
                        .storeId(record.getStoreId())
                        .productId(receivingItem.getProductId())
                        .productCode(receivingItem.getProductCode())
                        .productName(receivingItem.getProductName())
                        .specification(receivingItem.getSpecification())
                        .unit(receivingItem.getUnit())
                        .changeType(StatusEnum.WmsChangeType.PURCHASE_IN.getValue())
                        .changeQty(qualified)
                        .unitCost(orderItem != null ? orderItem.getUnitPrice() : null)
                        .sourceType(WmsInboundSupport.LOG_SOURCE_TYPE_INBOUND)
                        .sourceId(inbound.getId())
                        .sourceNo(inbound.getInboundNo())
                        .operatorId(record.getOperatorId())
                        .operatorName(record.getOperatorName())
                        .operateTime(record.getReceivingTime())
                        .remark("采购收货入库")
                        .build());
            }
        }

        WmsInboundOrder update = new WmsInboundOrder();
        update.setId(inbound.getId());
        update.setTotalQty(totalQty);
        update.setTotalAmount(totalAmount);
        inboundOrderMapper.updateById(update);
        inbound.setTotalQty(totalQty);
        inbound.setTotalAmount(totalAmount);

        log.info("[收货入库] receivingId: {}, inboundNo: {}, totalQty: {}",
                record.getId(), inbound.getInboundNo(), totalQty.stripTrailingZeros().toPlainString());
        return inbound;
    }

    private BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
