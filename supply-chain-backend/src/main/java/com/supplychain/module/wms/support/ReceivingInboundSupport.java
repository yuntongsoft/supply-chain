package com.supplychain.module.wms.support;

import cn.hutool.core.util.IdUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.util.DecimalScale;
import com.supplychain.module.finance.dto.LedgerMoveDTO;
import com.supplychain.module.finance.support.LedgerSupport;
import com.supplychain.module.product.entity.Product;
import com.supplychain.module.product.mapper.ProductMapper;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.store.entity.ReceivingItem;
import com.supplychain.module.store.entity.ReceivingRecord;
import com.supplychain.module.store.mapper.ReceivingItemMapper;
import com.supplychain.module.supplier.entity.Supplier;
import com.supplychain.module.supplier.mapper.SupplierMapper;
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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 收货入库单生成：门店确认收货后按「实收-破损」建入库单并加库存
 * 批次号由系统按「入库单号-行号」生成；填了生产日期的行按商品保质期推算有效期
 *
 * @author LiuShengDong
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

    /** 供应商未配置账期时的兜底天数，与 supplier.payment_term_days 的列默认值一致 */
    private static final int DEFAULT_PAYMENT_TERM_DAYS = 30;

    private final WmsInboundOrderMapper inboundOrderMapper;
    private final WmsInboundItemMapper inboundItemMapper;
    private final StoreWarehouseSupport storeWarehouseSupport;
    private final InventoryMovementSupport inventoryMovementSupport;
    private final SupplierMapper supplierMapper;
    private final LedgerSupport ledgerSupport;
    private final ProductMapper productMapper;
    private final ReceivingItemMapper receivingItemMapper;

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
        // 收货即入账：合格量 × 采购单价就是应付发生额，破损部分不进应付，
        // 由异常结案时的折让赔款分录单独冲减，否则索赔会被差额吞掉
        LocalDateTime receiveTime = record.getReceivingTime() != null ? record.getReceivingTime()
                : (record.getCreateTime() != null ? record.getCreateTime() : LocalDateTime.now());
        LocalDate bizDate = receiveTime.toLocalDate();
        Long supplierId = order == null ? null : order.getSupplierId();
        LocalDate dueDate = supplierId == null ? null : bizDate.plusDays(paymentTermDays(supplierId));
        Map<Long, Integer> validDaysMap = loadValidDays(items);
        int lineNo = 0;
        for (ReceivingItem receivingItem : items) {
            // 批次由系统按入库单号与行号生成，用户不维护批次；有效期只有填了生产日期才推算
            lineNo++;
            String batchNo = inbound.getInboundNo() + "-" + lineNo;
            LocalDate productionDate = receivingItem.getProductionDate();
            LocalDate expiryDate = deriveExpiry(productionDate, validDaysMap.get(receivingItem.getProductId()));
            receivingItem.setBatchNo(batchNo);
            receivingItem.setExpiryDate(expiryDate);
            receivingItemMapper.updateById(receivingItem);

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
            inboundItem.setBatchNo(batchNo);
            inboundItem.setProductionDate(productionDate);
            inboundItem.setExpiryDate(expiryDate);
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

            if (supplierId != null && qualified.signum() > 0) {
                if (amount == null || amount.signum() == 0) {
                    log.warn("[收货应付] 商品[{}]有合格数量但单价缺失，本次不入应付台账, receivingItemId: {}",
                            receivingItem.getProductName(), receivingItem.getId());
                } else {
                    ledgerSupport.record(LedgerMoveDTO.builder()
                            .entryType(StatusEnum.LedgerEntryType.PURCHASE_RECEIVING.getValue())
                            .partyId(supplierId)
                            .partyName(order.getSupplierName())
                            .amount(amount)
                            .bizDate(bizDate)
                            .dueDate(dueDate)
                            .orderId(order.getId())
                            .orderItemId(receivingItem.getOrderItemId())
                            .productId(receivingItem.getProductId())
                            .sourceType(LedgerSupport.SRC_RECEIVING_ITEM)
                            .sourceId(receivingItem.getId())
                            .sourceNo(order.getOrderNo())
                            .eventTime(receiveTime)
                            .operatorId(record.getOperatorId())
                            .operatorName(record.getOperatorName())
                            .remark("门店收货确认，按实收减破损计应付")
                            .build());
                }
            }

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
                        .batchNo(batchNo)
                        .productionDate(productionDate)
                        .expiryDate(expiryDate)
                        .supplierId(supplierId)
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

    private Map<Long, Integer> loadValidDays(List<ReceivingItem> items) {
        List<Long> productIds = items.stream()
                .map(ReceivingItem::getProductId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        if (productIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return productMapper.selectBatchIds(productIds).stream()
                // 0 与空都按未配置保质期处理，不推算有效期
                .filter(product -> product.getValidDays() != null && product.getValidDays() > 0)
                .collect(Collectors.toMap(Product::getId, Product::getValidDays));
    }

    private LocalDate deriveExpiry(LocalDate productionDate, Integer validDays) {
        if (productionDate == null || validDays == null || validDays <= 0) {
            return null;
        }
        return productionDate.plusDays(validDays);
    }

    /**
     * 账期取供应商当前配置，现结为 0；0 天与取不到配置都按业务日到期
     */
    private int paymentTermDays(Long supplierId) {
        Supplier supplier = supplierMapper.selectById(supplierId);
        return supplier == null || supplier.getPaymentTermDays() == null
                ? DEFAULT_PAYMENT_TERM_DAYS : supplier.getPaymentTermDays();
    }

    private BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
