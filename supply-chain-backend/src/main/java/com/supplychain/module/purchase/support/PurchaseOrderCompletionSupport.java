package com.supplychain.module.purchase.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.module.purchase.entity.PurchaseOrderAbnormal;
import com.supplychain.module.purchase.mapper.PurchaseOrderAbnormalMapper;
import com.supplychain.module.store.entity.ReceivingRecord;
import com.supplychain.module.store.mapper.ReceivingRecordMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 采购单完结时间：订单走完收货与异常处置的时刻
 * 取该单非占位收货记录的收货时间与已解除异常的解除时间中的最大值。
 * 采购单没有完结时间列，状态回写也不留痕，按最后一次改动（update_time）归期会被改备注、走异常刷新，
 * 所以报表与供应商业绩都以这里的事件为准；没有收货记录的订单没有完结时间，不落进任何期间。
 *
 * @author supply-chain
 * @since 2026-12-12
 */
@Component
@RequiredArgsConstructor
public class PurchaseOrderCompletionSupport {

    private final ReceivingRecordMapper receivingRecordMapper;
    private final PurchaseOrderAbnormalMapper abnormalMapper;

    /**
     * 指定订单的完结时间
     *
     * @param orderIds 采购单 ID，为空时返回空表
     * @return 采购单 ID → 完结时间，未收货的订单不在结果里
     */
    public Map<Long, LocalDateTime> completionTimes(Collection<Long> orderIds) {
        if (orderIds == null || orderIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, LocalDateTime> completionTimes = new HashMap<>();
        receivingRecordMapper.selectList(new LambdaQueryWrapper<ReceivingRecord>()
                        .select(ReceivingRecord::getOrderId, ReceivingRecord::getReceivingTime)
                        .in(ReceivingRecord::getOrderId, orderIds)
                        .eq(ReceivingRecord::getAbnormalPlaceholder, 0)
                        .isNotNull(ReceivingRecord::getReceivingTime))
                .forEach(record -> mergeLater(completionTimes, record.getOrderId(), record.getReceivingTime()));
        abnormalMapper.selectList(new LambdaQueryWrapper<PurchaseOrderAbnormal>()
                        .select(PurchaseOrderAbnormal::getOrderId, PurchaseOrderAbnormal::getResolveTime)
                        .in(PurchaseOrderAbnormal::getOrderId, orderIds)
                        .isNotNull(PurchaseOrderAbnormal::getResolveTime))
                .forEach(abnormal -> mergeLater(completionTimes, abnormal.getOrderId(), abnormal.getResolveTime()));
        return completionTimes;
    }

    /**
     * 完结时间落在区间内的订单
     * 先在窗口内圈出有事件的候选订单，再取各自最后一个事件判定是否落在窗口内；
     * 候选只说明这单有事件，不能直接当成完结。
     *
     * @param start 区间起（含）
     * @param end   区间止（含）
     * @return 采购单 ID → 完结时间
     */
    public Map<Long, LocalDateTime> completionTimesBetween(LocalDateTime start, LocalDateTime end) {
        if (start == null || end == null || end.isBefore(start)) {
            return Collections.emptyMap();
        }
        Set<Long> candidates = new HashSet<>();
        receivingRecordMapper.selectList(new LambdaQueryWrapper<ReceivingRecord>()
                        .select(ReceivingRecord::getOrderId)
                        .eq(ReceivingRecord::getAbnormalPlaceholder, 0)
                        .between(ReceivingRecord::getReceivingTime, start, end))
                .forEach(record -> candidates.add(record.getOrderId()));
        abnormalMapper.selectList(new LambdaQueryWrapper<PurchaseOrderAbnormal>()
                        .select(PurchaseOrderAbnormal::getOrderId)
                        .between(PurchaseOrderAbnormal::getResolveTime, start, end))
                .forEach(abnormal -> candidates.add(abnormal.getOrderId()));
        candidates.remove(null);
        return completionTimes(candidates).entrySet().stream()
                .filter(entry -> !entry.getValue().isBefore(start) && !entry.getValue().isAfter(end))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    private void mergeLater(Map<Long, LocalDateTime> target, Long orderId, LocalDateTime eventTime) {
        if (orderId == null || eventTime == null) {
            return;
        }
        target.merge(orderId, eventTime, (current, candidate) -> current.isAfter(candidate) ? current : candidate);
    }
}
