package com.supplychain.module.wms.service.impl;

import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.finance.support.LedgerSupport;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.store.mapper.StoreMapper;
import com.supplychain.module.system.entity.SysUser;
import com.supplychain.module.system.service.SysNotificationService;
import com.supplychain.module.wms.dto.InventoryMoveLine;
import com.supplychain.module.wms.dto.InventoryMoveResult;
import com.supplychain.module.wms.dto.WmsInventoryMoveDTO;
import com.supplychain.module.wms.dto.WmsStockRestoreDTO;
import com.supplychain.module.wms.entity.WmsOutboundItem;
import com.supplychain.module.wms.entity.WmsOutboundOrder;
import com.supplychain.module.wms.mapper.WmsInboundItemMapper;
import com.supplychain.module.wms.mapper.WmsOutboundItemMapper;
import com.supplychain.module.wms.mapper.WmsOutboundOrderMapper;
import com.supplychain.module.wms.support.InventoryMovementSupport;
import com.supplychain.module.wms.support.StoreWarehouseSupport;
import com.supplychain.module.wms.support.WmsOutboundSupport;
import com.supplychain.module.wms.support.WmsProductSupport;
import com.supplychain.module.wms.support.WmsSourceType;
import com.supplychain.module.wms.support.WmsStockRestoreSupport;
import com.supplychain.module.wms.support.WmsStoreNameSupport;
import com.supplychain.module.wms.vo.WmsOutboundAuditVO;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 出库单作废单元测试：待审核作废只改状态，已出库作废写类型 14 把库存加回；
 * 门店不能作废已出库单据，调拨凭证不在单据级作废。
 * 用真实的 WmsOutboundSupport 走回冲规则，只 mock 库存变动入口。
 *
 * @author LiuShengDong
 * @since 2026-11-27
 */
@ExtendWith(MockitoExtension.class)
class WmsOutboundServiceImplTest {

    private static final Long ORDER_ID = 700L;
    private static final Long WAREHOUSE_ID = 10L;
    private static final Long STORE_ID = 5L;
    private static final String OUTBOUND_NO = "OB-1";

    @Mock
    private WmsOutboundOrderMapper outboundOrderMapper;
    @Mock
    private WmsOutboundItemMapper outboundItemMapper;
    @Mock
    private WmsInboundItemMapper inboundItemMapper;
    @Mock
    private StoreMapper storeMapper;
    @Mock
    private PurchaseOrderMapper purchaseOrderMapper;
    @Mock
    private PurchaseOrderItemMapper purchaseOrderItemMapper;
    @Mock
    private StoreWarehouseSupport storeWarehouseSupport;
    @Mock
    private WmsStoreNameSupport storeNameSupport;
    @Mock
    private WmsProductSupport productSupport;
    @Mock
    private SysNotificationService notificationService;
    @Mock
    private InventoryMovementSupport inventoryMovementSupport;
    @Mock
    private WmsStockRestoreSupport stockRestoreSupport;
    @Mock
    private LedgerSupport ledgerSupport;

    /**
     * 脱离 MyBatis-Plus 容器时 lambda 列缓存不会装填，
     * LambdaUpdateWrapper.set 解析列名会直接抛「can not find lambda cache」
     */
    @BeforeAll
    static void installColumnCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, WmsOutboundOrder.class));
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, WmsOutboundItem.class));
    }

    /**
     * 审核通过按实际消耗批次拆明细：首行沿用原行，其余批次追加新行，
     * 拆分后各行数量与金额合计必须与登记时一致
     */
    @Test
    void auditShouldSplitOutboundItemByConsumedBatches() {
        WmsOutboundServiceImpl service = newService();
        WmsOutboundOrder order = outboundOrder();
        order.setStatus(StatusEnum.WmsOutboundStatus.PENDING_AUDIT.getValue());
        WmsOutboundItem item = item(21L, "3.00");
        item.setUnitPrice(new BigDecimal("10"));
        item.setAmount(new BigDecimal("30.00"));
        when(outboundOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);
        when(outboundItemMapper.selectList(any())).thenReturn(List.of(item));
        when(inventoryMovementSupport.moveWithCost(any())).thenReturn(InventoryMoveResult.builder()
                .afterQty(BigDecimal.ZERO)
                .unitCost(new BigDecimal("4.0000"))
                .costAmount(new BigDecimal("-12.00"))
                .lines(List.of(
                        moveLine("B1", "2027-01-01", "2.00"),
                        moveLine("B2", "2027-06-01", "1.00")))
                .build());
        when(outboundOrderMapper.update(any(), any())).thenReturn(1);

        withLogin(() -> service.audit(ORDER_ID, passAudit()));

        ArgumentCaptor<WmsInventoryMoveDTO> moveCaptor = ArgumentCaptor.forClass(WmsInventoryMoveDTO.class);
        verify(inventoryMovementSupport).moveWithCost(moveCaptor.capture());
        // 流水要能挂回明细，退货与作废才查得到原出库
        assertEquals(item.getId(), moveCaptor.getValue().getSourceItemId());
        assertEquals(StatusEnum.WmsChangeType.LOSS_OUT.getValue(), moveCaptor.getValue().getChangeType());

        assertEquals("B1", item.getBatchNo());
        assertEquals(LocalDate.of(2027, 1, 1), item.getExpiryDate());
        assertEquals(0, new BigDecimal("2.00").compareTo(item.getOutboundQty()));
        verify(outboundItemMapper).updateById(item);

        ArgumentCaptor<WmsOutboundItem> childCaptor = ArgumentCaptor.forClass(WmsOutboundItem.class);
        verify(outboundItemMapper).insert(childCaptor.capture());
        WmsOutboundItem child = childCaptor.getValue();
        assertEquals("B2", child.getBatchNo());
        assertEquals(LocalDate.of(2027, 6, 1), child.getExpiryDate());
        assertEquals(0, new BigDecimal("1.00").compareTo(child.getOutboundQty()));
        assertEquals(0, new BigDecimal("10.00").compareTo(child.getAmount()));
        // 拆行不改变整单金额：30 = 20 + 10
        assertEquals(0, new BigDecimal("30.00").compareTo(item.getAmount().add(child.getAmount())));
    }

    @Test
    void cancelOutboundShouldReverseStockWithType14() {
        WmsOutboundServiceImpl service = newService();
        WmsOutboundOrder order = outboundOrder();
        // 故意乱序传入，回冲必须按商品 ID 升序加锁
        List<WmsOutboundItem> items = List.of(item(22L, "2.00"), item(21L, "3.00"));
        when(outboundOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);
        when(outboundItemMapper.selectList(any())).thenReturn(items);
        when(outboundOrderMapper.update(any(), any())).thenReturn(1);

        withLogin(() -> service.cancel(ORDER_ID, null));

        ArgumentCaptor<WmsStockRestoreDTO> restoreCaptor = ArgumentCaptor.forClass(WmsStockRestoreDTO.class);
        verify(stockRestoreSupport, times(2)).restore(restoreCaptor.capture());
        List<WmsStockRestoreDTO> restores = restoreCaptor.getAllValues();
        // 明细没有批次快照，按原单 + 商品回补，不额外按批次过滤
        assertRestore(restores.get(0), 21L, "3.00", 521L);
        assertRestore(restores.get(1), 22L, "2.00", 522L);
        for (WmsStockRestoreDTO restore : restores) {
            assertEquals(ORDER_ID, restore.getOriginSourceId());
            assertEquals(OUTBOUND_NO, restore.getRestoreSourceNo());
            assertEquals(7L, restore.getOperatorId());
            assertEquals("总部管理员", restore.getOperatorName());
        }
        verifyNoInteractions(inventoryMovementSupport);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaUpdateWrapper<WmsOutboundOrder>> updateCaptor =
                ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(outboundOrderMapper).update(isNull(), updateCaptor.capture());
        assertTrue(updateCaptor.getValue().getSqlSet().contains("status="));
        assertTrue(updateCaptor.getValue().getParamNameValuePairs()
                .containsValue(StatusEnum.WmsOutboundStatus.CANCELLED.getValue()));
        verify(notificationService).notifyOutboundCancelled(STORE_ID, OUTBOUND_NO);
        // 报损这类出库与往来无关，不能误冲供应商的应付
        verifyNoInteractions(ledgerSupport);
    }

    /**
     * 同一商品跨批次出库后明细被拆成两行，作废要按各自批次分别回补，
     * 不能按商品一次性加回未分批库存行
     */
    @Test
    void cancelShouldRestoreEachSplitBatchOfSameProduct() {
        WmsOutboundServiceImpl service = newService();
        WmsOutboundOrder order = outboundOrder();
        WmsOutboundItem first = item(21L, "2.00");
        first.setBatchNo("B1");
        WmsOutboundItem second = item(21L, "1.00");
        second.setId(523L);
        second.setBatchNo("B2");
        when(outboundOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);
        when(outboundItemMapper.selectList(any())).thenReturn(List.of(first, second));
        when(outboundOrderMapper.update(any(), any())).thenReturn(1);

        withLogin(() -> service.cancel(ORDER_ID, null));

        ArgumentCaptor<WmsStockRestoreDTO> restoreCaptor = ArgumentCaptor.forClass(WmsStockRestoreDTO.class);
        verify(stockRestoreSupport, times(2)).restore(restoreCaptor.capture());
        WmsStockRestoreDTO firstRestore = restoreCaptor.getAllValues().get(0);
        assertEquals("B1", firstRestore.getOriginBatchNo());
        assertEquals(521L, firstRestore.getRestoreSourceItemId());
        WmsStockRestoreDTO secondRestore = restoreCaptor.getAllValues().get(1);
        assertEquals("B2", secondRestore.getOriginBatchNo());
        assertEquals(523L, secondRestore.getRestoreSourceItemId());
        assertEquals("wms_outbound_order:" + ORDER_ID + ":523:cancel", secondRestore.getActionKey());
    }

    /**
     * 采购退货出库单作废：库存加回之外还要按行冲回当初的退供分录，
     * 否则台账里会永久留着一次已经撤销的冲减，应付被凭空压低
     */
    @Test
    void cancelPurchaseReturnShouldReverseLedgerPerItem() {
        WmsOutboundServiceImpl service = newService();
        WmsOutboundOrder order = outboundOrder();
        order.setOutboundType(StatusEnum.WmsOutboundType.PURCHASE_RETURN.getValue());
        order.setSupplierId(30L);
        order.setSupplierName("供应商甲");
        order.setOrderId(900L);
        List<WmsOutboundItem> items = List.of(item(22L, "2.00"), item(21L, "3.00"));
        when(outboundOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);
        when(outboundItemMapper.selectList(any())).thenReturn(items);
        when(outboundOrderMapper.update(any(), any())).thenReturn(1);

        withLogin(() -> service.cancel(ORDER_ID, null));

        verify(ledgerSupport).reverseByKey(StatusEnum.LedgerEntryType.PURCHASE_RETURN.getValue(),
                LedgerSupport.SRC_OUTBOUND_ITEM, 521L, 7L, "总部管理员", "采购退货出库单作废，恢复应付");
        verify(ledgerSupport).reverseByKey(StatusEnum.LedgerEntryType.PURCHASE_RETURN.getValue(),
                LedgerSupport.SRC_OUTBOUND_ITEM, 522L, 7L, "总部管理员", "采购退货出库单作废，恢复应付");
    }

    @Test
    void cancelPendingShouldOnlyMarkCancelled() {
        WmsOutboundServiceImpl service = newService();
        WmsOutboundOrder order = outboundOrder();
        order.setStatus(StatusEnum.WmsOutboundStatus.PENDING_AUDIT.getValue());
        when(outboundOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);
        when(outboundOrderMapper.update(any(), any())).thenReturn(1);

        withLogin(() -> service.cancel(ORDER_ID, null));

        verifyNoInteractions(inventoryMovementSupport);
        verifyNoInteractions(stockRestoreSupport);
        verify(outboundItemMapper, never()).selectList(any());
        verify(notificationService).notifyOutboundCancelled(STORE_ID, OUTBOUND_NO);
    }

    @Test
    void storeShouldNotCancelAlreadyOutboundOrder() {
        WmsOutboundServiceImpl service = newService();
        WmsOutboundOrder order = outboundOrder();
        when(outboundOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> withLogin(() -> service.cancel(ORDER_ID, STORE_ID)));
        assertEquals("FORBIDDEN", exception.getErrorCode());
        verifyNoInteractions(inventoryMovementSupport);
        verifyNoInteractions(stockRestoreSupport);
        verify(outboundOrderMapper, never()).update(any(), any());
    }

    @Test
    void cancelShouldRejectTransferVoucher() {
        WmsOutboundServiceImpl service = newService();
        WmsOutboundOrder order = outboundOrder();
        order.setSourceType(WmsSourceType.TRANSFER);
        when(outboundOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.cancel(ORDER_ID, null));
        assertEquals("OUTBOUND_TRANSFER_LOCKED", exception.getErrorCode());
        verifyNoInteractions(inventoryMovementSupport);
        verifyNoInteractions(stockRestoreSupport);
        verify(outboundOrderMapper, never()).update(any(), any());
    }

    @Test
    void cancelShouldRejectTransferVoucherInAnyStatus() {
        WmsOutboundServiceImpl service = newService();
        WmsOutboundOrder order = outboundOrder();
        order.setStatus(StatusEnum.WmsOutboundStatus.PENDING_AUDIT.getValue());
        order.setSourceType(WmsSourceType.TRANSFER);
        when(outboundOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.cancel(ORDER_ID, null));
        assertEquals("OUTBOUND_TRANSFER_LOCKED", exception.getErrorCode());
        verifyNoInteractions(inventoryMovementSupport);
        verifyNoInteractions(stockRestoreSupport);
        verify(outboundOrderMapper, never()).update(any(), any());
    }

    @Test
    void cancelShouldRejectRejectedOrder() {
        WmsOutboundServiceImpl service = newService();
        WmsOutboundOrder order = outboundOrder();
        order.setStatus(StatusEnum.WmsOutboundStatus.REJECTED.getValue());
        when(outboundOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.cancel(ORDER_ID, null));
        assertEquals("INVALID_STATUS", exception.getErrorCode());
        verifyNoInteractions(inventoryMovementSupport);
        verifyNoInteractions(stockRestoreSupport);
    }

    private WmsOutboundServiceImpl newService() {
        return new WmsOutboundServiceImpl(outboundOrderMapper, outboundItemMapper, storeMapper,
                purchaseOrderMapper, purchaseOrderItemMapper, storeWarehouseSupport,
                new WmsOutboundSupport(outboundItemMapper, inboundItemMapper, inventoryMovementSupport,
                        stockRestoreSupport, ledgerSupport),
                storeNameSupport, productSupport, notificationService);
    }

    private WmsOutboundOrder outboundOrder() {
        WmsOutboundOrder order = new WmsOutboundOrder();
        order.setId(ORDER_ID);
        order.setOutboundNo(OUTBOUND_NO);
        order.setWarehouseId(WAREHOUSE_ID);
        order.setStoreId(STORE_ID);
        order.setOutboundType(StatusEnum.WmsOutboundType.LOSS.getValue());
        order.setSourceType(WmsSourceType.STORE_SUBMIT);
        order.setStatus(StatusEnum.WmsOutboundStatus.OUTBOUND.getValue());
        return order;
    }

    private WmsOutboundItem item(Long productId, String outboundQty) {
        WmsOutboundItem item = new WmsOutboundItem();
        item.setId(productId + 500);
        item.setOutboundId(ORDER_ID);
        item.setProductId(productId);
        item.setProductCode("P" + productId);
        item.setProductName("商品" + productId);
        item.setSpecification("规格");
        item.setUnit("斤");
        item.setOutboundQty(new BigDecimal(outboundQty));
        return item;
    }

    private InventoryMoveLine moveLine(String batchNo, String expiryDate, String qty) {
        return InventoryMoveLine.builder()
                .batchNo(batchNo)
                .expiryDate(LocalDate.parse(expiryDate))
                .changeQty(new BigDecimal(qty).negate())
                .build();
    }

    private WmsOutboundAuditVO passAudit() {
        WmsOutboundAuditVO audit = new WmsOutboundAuditVO();
        audit.setPass(true);
        return audit;
    }

    private void assertRestore(WmsStockRestoreDTO restore, Long productId, String qty, Long itemId) {
        assertEquals(productId, restore.getProductId());
        assertEquals(WAREHOUSE_ID, restore.getWarehouseId());
        assertEquals(STORE_ID, restore.getStoreId());
        assertEquals(StatusEnum.WmsChangeType.OUTBOUND_CANCEL_IN.getValue(), restore.getChangeType());
        assertEquals("wms_outbound_order", restore.getOriginSourceType());
        assertEquals(ORDER_ID, restore.getOriginSourceId());
        assertNull(restore.getOriginBatchNo());
        assertEquals("wms_outbound_order", restore.getRestoreSourceType());
        assertEquals(ORDER_ID, restore.getRestoreSourceId());
        assertEquals(itemId, restore.getRestoreSourceItemId());
        assertEquals("wms_outbound_order:" + ORDER_ID + ":" + itemId + ":cancel", restore.getActionKey());
        assertEquals(0, new BigDecimal(qty).compareTo(restore.getRequestedQty()));
    }

    private void withLogin(Runnable action) {
        try (MockedStatic<StpUtil> ignored = installLogin()) {
            action.run();
        }
    }

    private MockedStatic<StpUtil> installLogin() {
        SysUser user = new SysUser();
        user.setId(7L);
        user.setUsername("admin");
        user.setRealName("总部管理员");
        SaSession session = mock(SaSession.class);
        when(session.get("user")).thenReturn(user);
        MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class);
        stpUtil.when(StpUtil::isLogin).thenReturn(true);
        stpUtil.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
        stpUtil.when(StpUtil::getTokenSession).thenReturn(session);
        return stpUtil;
    }
}
