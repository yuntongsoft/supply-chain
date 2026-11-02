package com.supplychain.module.purchase.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.store.entity.ReceivingRecord;
import com.supplychain.module.store.mapper.ReceivingRecordMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 采购单收货状态推进器
 * <p>
 * 门店正常收货与异常处理两条链路都会回写采购单状态，规则统一在此维护：
 * 以“订单涉及的门店是否都已提交收货记录”判定完成度，以收货记录中是否含异常判定异常程度。
 *
 * @author supply-chain
 * @since 2026-11-02
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PurchaseOrderReceivingStatusUpdater {

    /**
     * 采购单 Mapper，回写采购单状态
     */
    private final PurchaseOrderMapper purchaseOrderMapper;
    /**
     * 采购单明细 Mapper，获取订单涉及的门店
     */
    private final PurchaseOrderItemMapper purchaseOrderItemMapper;
    /**
     * 收货记录 Mapper，获取各门店的收货与异常情况
     */
    private final ReceivingRecordMapper receivingRecordMapper;

    /**
     * 根据收货记录重新计算并回写采购单状态
     *
     * @param orderId 采购单 ID
     */
    public void update(Long orderId) {
        Set<Long> orderStoreIds = purchaseOrderItemMapper.selectList(
                        new LambdaQueryWrapper<PurchaseOrderItem>()
                                .eq(PurchaseOrderItem::getOrderId, orderId))
                .stream()
                .map(PurchaseOrderItem::getStoreId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        List<ReceivingRecord> records = receivingRecordMapper.selectList(
                new LambdaQueryWrapper<ReceivingRecord>()
                        .eq(ReceivingRecord::getOrderId, orderId));
        Set<Long> receivedStoreIds = records.stream()
                .map(ReceivingRecord::getStoreId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        boolean allStoresReceived = !orderStoreIds.isEmpty() && receivedStoreIds.containsAll(orderStoreIds);

        long abnormalCount = records.stream()
                .filter(r -> StatusEnum.ReceivingStatus.EXCEPTION.getValue().equals(r.getStatus()))
                .count();

        PurchaseOrder orderUpdate = new PurchaseOrder();
        orderUpdate.setId(orderId);
        if (allStoresReceived) {
            if (abnormalCount > 0) {
                orderUpdate.setStatus(abnormalCount == records.size()
                        ? StatusEnum.PurchaseOrderStatus.ABNORMAL.getValue()
                        : StatusEnum.PurchaseOrderStatus.PARTIALLY_ABNORMAL.getValue());
            } else {
                orderUpdate.setStatus(StatusEnum.PurchaseOrderStatus.RECEIVED.getValue());
            }
        } else {
            orderUpdate.setStatus(abnormalCount > 0
                    ? StatusEnum.PurchaseOrderStatus.PARTIALLY_ABNORMAL.getValue()
                    : StatusEnum.PurchaseOrderStatus.PARTIALLY_RECEIVED.getValue());
        }

        purchaseOrderMapper.updateById(orderUpdate);
        log.info("[更新采购单状态] 订单ID: {}, 新状态: {}", orderId, orderUpdate.getStatus());
    }
}
