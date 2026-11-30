package com.supplychain.module.purchase.support;

import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.stp.StpUtil;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderAbnormal;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.purchase.mapper.PurchaseOrderAbnormalMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.purchase.vo.StoreAbnormalSubmitVO;
import com.supplychain.module.store.entity.ReceivingRecord;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.mapper.ReceivingRecordMapper;
import com.supplychain.module.store.mapper.StoreMapper;
import com.supplychain.module.supplier.service.SupplierManagementService;
import com.supplychain.module.system.dto.AdminUserDTO;
import com.supplychain.module.system.service.SysNotificationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 管理员标记异常主链的单元测试
 */
@ExtendWith(MockitoExtension.class)
class AbnormalSubmitSupportTest {

    @Mock
    private PurchaseOrderAbnormalMapper abnormalMapper;
    @Mock
    private PurchaseOrderMapper purchaseOrderMapper;
    @Mock
    private PurchaseOrderItemMapper purchaseOrderItemMapper;
    @Mock
    private ReceivingRecordMapper receivingRecordMapper;
    @Mock
    private StoreMapper storeMapper;
    @Mock
    private SupplierManagementService supplierManagementService;
    @Mock
    private SysNotificationService sysNotificationService;
    @Mock
    private TransactionTemplate transactionTemplate;
    @Mock
    private PurchaseOrderReceivingStatusUpdater receivingStatusUpdater;

    @Test
    void adminMarkAbnormalShouldCreateReceivingRecordsAndNotify() {
        AbnormalSubmitSupport support = newSupport();

        PurchaseOrder order = new PurchaseOrder();
        order.setId(500L);
        order.setSupplierId(30L);
        order.setOrderNo("PO-1");
        order.setStatus(StatusEnum.PurchaseOrderStatus.PENDING_DELIVERY.getValue());

        PurchaseOrderItem storeItemA = new PurchaseOrderItem();
        storeItemA.setOrderId(500L);
        storeItemA.setStoreId(1L);
        PurchaseOrderItem storeItemB = new PurchaseOrderItem();
        storeItemB.setOrderId(500L);
        storeItemB.setStoreId(2L);

        Store storeA = new Store();
        storeA.setId(1L);
        storeA.setStoreName("门店A");
        Store storeB = new Store();
        storeB.setId(2L);
        storeB.setStoreName("门店B");

        StoreAbnormalSubmitVO vo = new StoreAbnormalSubmitVO();
        vo.setAbnormalType("QUANTITY");
        vo.setDescription("少件");

        when(purchaseOrderMapper.selectByIdForUpdate(500L)).thenReturn(order);
        when(abnormalMapper.selectCount(any())).thenReturn(0L);
        when(purchaseOrderItemMapper.selectList(any())).thenReturn(List.of(storeItemA, storeItemB));
        when(storeMapper.selectBatchIds(anyCollection())).thenReturn(List.of(storeA, storeB));
        when(receivingRecordMapper.selectOne(any())).thenReturn(null);

        AdminUserDTO adminUser = AdminUserDTO.builder().id(7L).username("admin").build();
        SaSession session = mock(SaSession.class);
        when(session.get("account")).thenReturn(adminUser);
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            stpUtil.when(StpUtil::getTokenSession).thenReturn(session);

            support.adminMarkAbnormal(500L, vo);
        }

        ArgumentCaptor<PurchaseOrderAbnormal> abnormalCaptor =
                ArgumentCaptor.forClass(PurchaseOrderAbnormal.class);
        verify(abnormalMapper).insert(abnormalCaptor.capture());
        PurchaseOrderAbnormal abnormal = abnormalCaptor.getValue();
        assertEquals(500L, abnormal.getOrderId());
        assertEquals("QUANTITY", abnormal.getAbnormalType());
        assertEquals("[管理员标记] 少件", abnormal.getDescription());
        assertEquals(StatusEnum.AbnormalStatus.PENDING.getCode(), abnormal.getAbnormalStatus());
        assertEquals(7L, abnormal.getOperatorId());
        assertEquals("admin", abnormal.getOperatorName());

        ArgumentCaptor<ReceivingRecord> recordCaptor = ArgumentCaptor.forClass(ReceivingRecord.class);
        verify(receivingRecordMapper, times(2)).insert(recordCaptor.capture());
        List<ReceivingRecord> records = recordCaptor.getAllValues();
        assertEquals(List.of(1L, 2L), records.stream().map(ReceivingRecord::getStoreId).sorted().toList());
        assertEquals(List.of("门店A", "门店B"),
                records.stream().map(ReceivingRecord::getStoreName).sorted().toList());
        assertEquals(List.of(StatusEnum.ReceivingStatus.EXCEPTION.getValue(),
                        StatusEnum.ReceivingStatus.EXCEPTION.getValue()),
                records.stream().map(ReceivingRecord::getStatus).toList());
        assertEquals(List.of(1, 1),
                records.stream().map(ReceivingRecord::getAbnormalPlaceholder).toList());
        assertEquals(List.of("[管理员标记] 少件", "[管理员标记] 少件"),
                records.stream().map(ReceivingRecord::getRemark).toList());
        assertEquals(List.of(7L, 7L), records.stream().map(ReceivingRecord::getOperatorId).toList());

        ArgumentCaptor<PurchaseOrderItem> itemCaptor = ArgumentCaptor.forClass(PurchaseOrderItem.class);
        verify(purchaseOrderItemMapper).update(itemCaptor.capture(), any());
        assertEquals(StatusEnum.ReceivingStatus.EXCEPTION.getValue(), itemCaptor.getValue().getPickingStatus());

        verify(receivingStatusUpdater).update(500L);
        verify(sysNotificationService).notifyAbnormalToStoreAndSupplier(1L, 30L, "PO-1");
        verify(sysNotificationService).notifyAbnormalToStoreAndSupplier(2L, 30L, "PO-1");
        verify(supplierManagementService).recalculateSupplierStats(30L);
    }

    @Test
    void adminMarkAbnormalShouldRejectDuplicatePendingAbnormal() {
        AbnormalSubmitSupport support = newSupport();

        PurchaseOrder order = new PurchaseOrder();
        order.setId(500L);
        order.setStatus(StatusEnum.PurchaseOrderStatus.PENDING_DELIVERY.getValue());

        StoreAbnormalSubmitVO vo = new StoreAbnormalSubmitVO();
        vo.setAbnormalType("QUANTITY");
        vo.setDescription("少件");

        when(purchaseOrderMapper.selectByIdForUpdate(500L)).thenReturn(order);
        when(abnormalMapper.selectCount(any())).thenReturn(1L);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> support.adminMarkAbnormal(500L, vo));
        assertEquals("DUPLICATE_ABNORMAL", exception.getErrorCode());
        verifyNoInteractions(receivingRecordMapper, sysNotificationService, supplierManagementService);
    }

    @Test
    void adminMarkAbnormalShouldCapturePreAbnormalStage() {
        AbnormalSubmitSupport support = newSupport();

        PurchaseOrder order = new PurchaseOrder();
        order.setId(500L);
        order.setSupplierId(30L);
        order.setOrderNo("PO-1");
        order.setStatus(StatusEnum.PurchaseOrderStatus.PICKING.getValue());

        PurchaseOrderItem item = new PurchaseOrderItem();
        item.setOrderId(500L);
        item.setStoreId(1L);

        Store store = new Store();
        store.setId(1L);
        store.setStoreName("门店A");

        StoreAbnormalSubmitVO vo = new StoreAbnormalSubmitVO();
        vo.setAbnormalType("QUANTITY");
        vo.setDescription("少件");

        when(purchaseOrderMapper.selectByIdForUpdate(500L)).thenReturn(order);
        when(abnormalMapper.selectCount(any())).thenReturn(0L);
        when(purchaseOrderItemMapper.selectList(any())).thenReturn(List.of(item));
        when(storeMapper.selectBatchIds(anyCollection())).thenReturn(List.of(store));
        when(receivingRecordMapper.selectOne(any())).thenReturn(null);

        AdminUserDTO adminUser = AdminUserDTO.builder().id(7L).username("admin").build();
        SaSession session = mock(SaSession.class);
        when(session.get("account")).thenReturn(adminUser);
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            stpUtil.when(StpUtil::getTokenSession).thenReturn(session);

            support.adminMarkAbnormal(500L, vo);
        }

        ArgumentCaptor<PurchaseOrder> orderCaptor = ArgumentCaptor.forClass(PurchaseOrder.class);
        verify(purchaseOrderMapper).updateById(orderCaptor.capture());
        assertEquals(StatusEnum.PurchaseOrderStatus.PICKING.getValue(),
                orderCaptor.getValue().getPreAbnormalStatus(),
                "首次上报异常时记录异常前阶段");
        verify(receivingStatusUpdater).update(500L);
    }

    @Test
    void adminMarkAbnormalShouldRejectCompletedOrder() {
        AbnormalSubmitSupport support = newSupport();

        PurchaseOrder order = new PurchaseOrder();
        order.setId(500L);
        order.setStatus(StatusEnum.PurchaseOrderStatus.RECEIVED.getValue());

        StoreAbnormalSubmitVO vo = new StoreAbnormalSubmitVO();
        vo.setAbnormalType("QUANTITY");
        vo.setDescription("少件");

        when(purchaseOrderMapper.selectByIdForUpdate(500L)).thenReturn(order);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> support.adminMarkAbnormal(500L, vo));
        assertEquals("INVALID_STATUS", exception.getErrorCode());
        verifyNoInteractions(abnormalMapper);
    }

    private AbnormalSubmitSupport newSupport() {
        return new AbnormalSubmitSupport(abnormalMapper, purchaseOrderMapper, purchaseOrderItemMapper,
                receivingRecordMapper, storeMapper, supplierManagementService, sysNotificationService,
                transactionTemplate, receivingStatusUpdater);
    }
}
