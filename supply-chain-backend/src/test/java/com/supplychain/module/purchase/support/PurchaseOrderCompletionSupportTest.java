package com.supplychain.module.purchase.support;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.supplychain.module.purchase.entity.PurchaseOrderAbnormal;
import com.supplychain.module.purchase.mapper.PurchaseOrderAbnormalMapper;
import com.supplychain.module.store.entity.ReceivingRecord;
import com.supplychain.module.store.mapper.ReceivingRecordMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 完结事件是报表和供应商业绩的归期依据：取最后一笔收货或异常解除，
 * 占位记录不算，窗口内有一笔事件也不代表完结发生在窗口内。
 */
@ExtendWith(MockitoExtension.class)
class PurchaseOrderCompletionSupportTest {

    @Mock
    private ReceivingRecordMapper receivingRecordMapper;
    @Mock
    private PurchaseOrderAbnormalMapper abnormalMapper;

    private PurchaseOrderCompletionSupport support;

    @BeforeAll
    static void installColumnCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfo recordTable = TableInfoHelper.initTableInfo(assistant, ReceivingRecord.class);
        LambdaUtils.installCache(recordTable);
        TableInfo abnormalTable = TableInfoHelper.initTableInfo(assistant, PurchaseOrderAbnormal.class);
        LambdaUtils.installCache(abnormalTable);
    }

    @BeforeEach
    void setUp() {
        support = new PurchaseOrderCompletionSupport(receivingRecordMapper, abnormalMapper);
    }

    @Test
    void completionTimeShouldTakeLastReceipt() {
        ReceivingRecord first = record(1L, LocalDateTime.of(2026, 12, 1, 9, 0));
        ReceivingRecord last = record(1L, LocalDateTime.of(2026, 12, 3, 10, 0));
        when(receivingRecordMapper.selectList(any())).thenReturn(List.of(first, last));
        when(abnormalMapper.selectList(any())).thenReturn(List.of());

        Map<Long, LocalDateTime> completionTimes = support.completionTimes(List.of(1L));

        assertEquals(LocalDateTime.of(2026, 12, 3, 10, 0), completionTimes.get(1L));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Wrapper<ReceivingRecord>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(receivingRecordMapper).selectList(captor.capture());
        // 占位记录只是为上报异常建的空壳，不能当成一次收货
        assertTrue(captor.getValue().getSqlSegment().contains("abnormal_placeholder"));
    }

    @Test
    void resolvedAbnormalShouldExtendCompletionTime() {
        when(receivingRecordMapper.selectList(any()))
                .thenReturn(List.of(record(1L, LocalDateTime.of(2026, 12, 3, 10, 0))));
        PurchaseOrderAbnormal resolved = new PurchaseOrderAbnormal();
        resolved.setOrderId(1L);
        resolved.setResolveTime(LocalDateTime.of(2026, 12, 5, 18, 0));
        when(abnormalMapper.selectList(any())).thenReturn(List.of(resolved));

        assertEquals(LocalDateTime.of(2026, 12, 5, 18, 0), support.completionTimes(List.of(1L)).get(1L));
    }

    @Test
    void betweenShouldJudgeByLastEventNotAnyEventInRange() {
        // 订单 1 窗口内有收货，但最后一笔在 12-20；订单 2 的最后一笔落在窗口内
        ReceivingRecord order1InRange = record(1L, LocalDateTime.of(2026, 12, 3, 10, 0));
        ReceivingRecord order2 = record(2L, LocalDateTime.of(2026, 12, 4, 10, 0));
        when(receivingRecordMapper.selectList(any()))
                .thenReturn(List.of(order1InRange, order2))
                .thenReturn(List.of(order1InRange, record(1L, LocalDateTime.of(2026, 12, 20, 10, 0)), order2));
        when(abnormalMapper.selectList(any())).thenReturn(List.of());

        Map<Long, LocalDateTime> completionTimes = support.completionTimesBetween(
                LocalDateTime.of(2026, 12, 1, 0, 0), LocalDateTime.of(2026, 12, 10, 23, 59, 59));

        assertEquals(Set.of(2L), completionTimes.keySet());
    }

    @Test
    void orderWithoutReceiptShouldHaveNoCompletionTime() {
        when(receivingRecordMapper.selectList(any())).thenReturn(List.of());
        when(abnormalMapper.selectList(any())).thenReturn(List.of());

        assertTrue(support.completionTimes(List.of(3L)).isEmpty());
    }

    private ReceivingRecord record(Long orderId, LocalDateTime receivingTime) {
        ReceivingRecord record = new ReceivingRecord();
        record.setOrderId(orderId);
        record.setReceivingTime(receivingTime);
        record.setAbnormalPlaceholder(0);
        return record;
    }
}
