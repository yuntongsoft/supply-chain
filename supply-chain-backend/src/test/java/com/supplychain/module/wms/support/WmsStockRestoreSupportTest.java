package com.supplychain.module.wms.support;

import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.wms.dto.WmsInventoryMoveDTO;
import com.supplychain.module.wms.dto.WmsStockRestoreDTO;
import com.supplychain.module.wms.entity.WmsInventoryLog;
import com.supplychain.module.wms.entity.WmsStockRestoreAction;
import com.supplychain.module.wms.mapper.WmsInventoryLogMapper;
import com.supplychain.module.wms.mapper.WmsStockRestoreActionMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 退货与作废回原批次：按原流水顺序消耗恢复额度逐批补回，
 * 额度不足或未核实时剩余量补进未分批库存行，同一 action_key 重放不二次回补；
 * 撤销恢复时按补货流水回到同一批次出库，批次被卖空的部分按先到期先出兜底
 *
 * @author LiuShengDong
 * @since 2026-12-13
 */
@ExtendWith(MockitoExtension.class)
class WmsStockRestoreSupportTest {

    private static final Long WAREHOUSE_ID = 10L;
    private static final Long STORE_ID = 5L;
    private static final Long PRODUCT_ID = 21L;
    private static final Long ACTION_ID = 55L;
    private static final String ACTION_KEY = "sale_order:900:901:cancel";

    @Mock
    private WmsInventoryLogMapper inventoryLogMapper;
    @Mock
    private WmsStockRestoreActionMapper restoreActionMapper;
    @Mock
    private InventoryMovementSupport inventoryMovementSupport;

    @InjectMocks
    private WmsStockRestoreSupport stockRestoreSupport;

    @Test
    void restoreShouldConsumeQuotaAcrossOriginLogsAndMoveEachBatch() {
        when(restoreActionMapper.insertIgnore(eq(ACTION_KEY), any(), any(), any(), any(), any(), any()))
                .thenReturn(1);
        when(restoreActionMapper.selectByActionKey(ACTION_KEY)).thenReturn(action(null));
        WmsInventoryLog first = originLog(101L, "B1", "-3.00", "0.00",
                "2.0000", LocalDate.of(2026, 12, 1));
        WmsInventoryLog second = originLog(102L, "B2", "-2.00", "0.50",
                "3.0000", LocalDate.of(2027, 1, 1));
        when(inventoryLogMapper.selectRestorableLogsForUpdate("sale_order", 900L, 901L, PRODUCT_ID, null))
                .thenReturn(List.of(first, second));
        when(inventoryLogMapper.increaseRestoredQty(any(), any())).thenReturn(1);

        BigDecimal restored = stockRestoreSupport.restore(cmd("4.00"));

        assertEquals(0, new BigDecimal("4.00").compareTo(restored));
        verify(inventoryLogMapper).increaseRestoredQty(101L, new BigDecimal("3.00"));
        verify(inventoryLogMapper).increaseRestoredQty(102L, new BigDecimal("1.00"));
        ArgumentCaptor<WmsInventoryMoveDTO> captor = ArgumentCaptor.forClass(WmsInventoryMoveDTO.class);
        verify(inventoryMovementSupport, times(2)).move(captor.capture());
        List<WmsInventoryMoveDTO> moves = captor.getAllValues();
        assertEquals("B1", moves.get(0).getBatchNo());
        assertEquals(0, new BigDecimal("3.00").compareTo(moves.get(0).getChangeQty()));
        assertEquals(101L, moves.get(0).getOriginalLogId());
        assertEquals(0, new BigDecimal("2.0000").compareTo(moves.get(0).getUnitCost()));
        assertEquals("B2", moves.get(1).getBatchNo());
        assertEquals(0, new BigDecimal("1.00").compareTo(moves.get(1).getChangeQty()));
        assertEquals(102L, moves.get(1).getOriginalLogId());
        for (WmsInventoryMoveDTO move : moves) {
            assertEquals(ACTION_ID, move.getRestoreActionId());
            assertEquals(StatusEnum.WmsChangeType.SALES_RETURN_IN.getValue(), move.getChangeType());
            assertEquals("sale_return_order", move.getSourceType());
            assertEquals(910L, move.getSourceId());
            assertEquals(911L, move.getSourceItemId());
            assertEquals(WAREHOUSE_ID, move.getWarehouseId());
            assertEquals(STORE_ID, move.getStoreId());
            assertEquals(7L, move.getOperatorId());
        }
        verify(restoreActionMapper).complete(ACTION_KEY, new BigDecimal("4.00"));
    }

    @Test
    void restoreShouldFallbackToUnbatchedMoveWhenNoOriginLogs() {
        when(restoreActionMapper.insertIgnore(eq(ACTION_KEY), any(), any(), any(), any(), any(), any()))
                .thenReturn(1);
        when(restoreActionMapper.selectByActionKey(ACTION_KEY)).thenReturn(action(null));
        when(inventoryLogMapper.selectRestorableLogsForUpdate("sale_order", 900L, 901L, PRODUCT_ID, null))
                .thenReturn(List.of());

        BigDecimal restored = stockRestoreSupport.restore(cmd("2.00"));

        assertEquals(0, new BigDecimal("2.00").compareTo(restored));
        verify(restoreActionMapper).complete(ACTION_KEY, BigDecimal.ZERO);
        ArgumentCaptor<WmsInventoryMoveDTO> captor = ArgumentCaptor.forClass(WmsInventoryMoveDTO.class);
        verify(inventoryMovementSupport).move(captor.capture());
        WmsInventoryMoveDTO move = captor.getValue();
        assertNull(move.getBatchNo());
        assertNull(move.getSourceItemId());
        assertNull(move.getOriginalLogId());
        assertNull(move.getRestoreActionId());
        assertEquals(0, new BigDecimal("2.00").compareTo(move.getChangeQty()));
        assertEquals(0, new BigDecimal("1.5000").compareTo(move.getUnitCost()));
        assertEquals(StatusEnum.WmsChangeType.SALES_RETURN_IN.getValue(), move.getChangeType());
    }

    @Test
    void restoreShouldReturnFirstResultOnReplay() {
        when(restoreActionMapper.insertIgnore(eq(ACTION_KEY), any(), any(), any(), any(), any(), any()))
                .thenReturn(0);
        when(restoreActionMapper.selectByActionKey(ACTION_KEY))
                .thenReturn(action(new BigDecimal("2.00")));

        BigDecimal restored = stockRestoreSupport.restore(cmd("2.00"));

        assertEquals(0, new BigDecimal("2.00").compareTo(restored));
        verifyNoInteractions(inventoryLogMapper);
        verifyNoInteractions(inventoryMovementSupport);
        verify(restoreActionMapper, never()).complete(any(), any());
    }

    @Test
    void restoreShouldSkipNonPositiveQuantity() {
        BigDecimal restored = stockRestoreSupport.restore(cmd("0"));

        assertEquals(0, BigDecimal.ZERO.compareTo(restored));
        verifyNoInteractions(inventoryLogMapper);
        verifyNoInteractions(restoreActionMapper);
        verifyNoInteractions(inventoryMovementSupport);
    }

    @Test
    void restoreShouldFailWhenQuotaAlreadyTaken() {
        when(restoreActionMapper.insertIgnore(eq(ACTION_KEY), any(), any(), any(), any(), any(), any()))
                .thenReturn(1);
        when(restoreActionMapper.selectByActionKey(ACTION_KEY)).thenReturn(action(null));
        when(inventoryLogMapper.selectRestorableLogsForUpdate("sale_order", 900L, 901L, PRODUCT_ID, null))
                .thenReturn(List.of(originLog(101L, "B1", "-3.00", "0.00", "2.0000", null)));
        when(inventoryLogMapper.increaseRestoredQty(any(), any())).thenReturn(0);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> stockRestoreSupport.restore(cmd("2.00")));

        assertEquals("STOCK_RESTORE_CONFLICT", exception.getErrorCode());
        verifyNoInteractions(inventoryMovementSupport);
        verify(restoreActionMapper, never()).complete(any(), any());
    }

    @Test
    void reverseShouldReissueRestoredBatchesAndReleaseQuota() {
        when(restoreActionMapper.selectByActionKey(ACTION_KEY))
                .thenReturn(action(new BigDecimal("3.00")));
        when(inventoryLogMapper.selectRestoreLogsForUpdate(ACTION_ID, "sale_return_order", 910L, 911L))
                .thenReturn(List.of(restoreLog(201L, "B1", 101L, "2.00"),
                        restoreLog(202L, "B2", 102L, "1.00")));
        when(inventoryLogMapper.decreaseRestoredQty(any(), any())).thenReturn(1);
        when(inventoryMovementSupport.availableQty(WAREHOUSE_ID, PRODUCT_ID, "B1"))
                .thenReturn(new BigDecimal("5.00"));
        when(inventoryMovementSupport.availableQty(WAREHOUSE_ID, PRODUCT_ID, "B2"))
                .thenReturn(new BigDecimal("5.00"));

        stockRestoreSupport.reverseRestore(reverseCmd("3.00"));

        verify(inventoryLogMapper).decreaseRestoredQty(101L, new BigDecimal("2.00"));
        verify(inventoryLogMapper).decreaseRestoredQty(102L, new BigDecimal("1.00"));
        ArgumentCaptor<WmsInventoryMoveDTO> captor = ArgumentCaptor.forClass(WmsInventoryMoveDTO.class);
        verify(inventoryMovementSupport, times(2)).move(captor.capture());
        List<WmsInventoryMoveDTO> moves = captor.getAllValues();
        assertEquals("B1", moves.get(0).getBatchNo());
        assertEquals(Boolean.TRUE, moves.get(0).getForceBatch());
        assertEquals(0, new BigDecimal("-2.00").compareTo(moves.get(0).getChangeQty()));
        assertEquals("B2", moves.get(1).getBatchNo());
        assertEquals(0, new BigDecimal("-1.00").compareTo(moves.get(1).getChangeQty()));
        for (WmsInventoryMoveDTO move : moves) {
            assertEquals(StatusEnum.WmsChangeType.INBOUND_CANCEL_OUT.getValue(), move.getChangeType());
            assertEquals("sale_return_order", move.getSourceType());
            assertEquals(910L, move.getSourceId());
            assertEquals("SR-1", move.getSourceNo());
            assertNull(move.getSourceItemId());
            assertNull(move.getOriginalLogId());
            assertEquals(WAREHOUSE_ID, move.getWarehouseId());
            assertEquals(STORE_ID, move.getStoreId());
        }
    }

    /**
     * 退货与作废之间该批次被卖掉时，只能从批次里扣到剩余可用量，其余按先到期先出兜底，
     * 不能整笔失败也不能超扣
     */
    @Test
    void reverseShouldFallbackToFefoWhenRestoredBatchAlreadyConsumed() {
        when(restoreActionMapper.selectByActionKey(ACTION_KEY))
                .thenReturn(action(new BigDecimal("2.00")));
        when(inventoryLogMapper.selectRestoreLogsForUpdate(ACTION_ID, "sale_return_order", 910L, 911L))
                .thenReturn(List.of(restoreLog(201L, "B1", 101L, "2.00")));
        when(inventoryLogMapper.decreaseRestoredQty(any(), any())).thenReturn(1);
        when(inventoryMovementSupport.availableQty(WAREHOUSE_ID, PRODUCT_ID, "B1"))
                .thenReturn(new BigDecimal("0.50"));

        stockRestoreSupport.reverseRestore(reverseCmd("2.00"));

        ArgumentCaptor<WmsInventoryMoveDTO> captor = ArgumentCaptor.forClass(WmsInventoryMoveDTO.class);
        verify(inventoryMovementSupport, times(2)).move(captor.capture());
        List<WmsInventoryMoveDTO> moves = captor.getAllValues();
        assertEquals("B1", moves.get(0).getBatchNo());
        assertEquals(Boolean.TRUE, moves.get(0).getForceBatch());
        assertEquals(0, new BigDecimal("-0.50").compareTo(moves.get(0).getChangeQty()));
        assertNull(moves.get(1).getBatchNo());
        assertNull(moves.get(1).getForceBatch());
        assertEquals(0, new BigDecimal("-1.50").compareTo(moves.get(1).getChangeQty()));
    }

    @Test
    void reverseShouldFefoRequestedQtyWhenNoRestoreVoucher() {
        when(restoreActionMapper.selectByActionKey(ACTION_KEY)).thenReturn(null);

        stockRestoreSupport.reverseRestore(reverseCmd("2.00"));

        verifyNoInteractions(inventoryLogMapper);
        ArgumentCaptor<WmsInventoryMoveDTO> captor = ArgumentCaptor.forClass(WmsInventoryMoveDTO.class);
        verify(inventoryMovementSupport).move(captor.capture());
        WmsInventoryMoveDTO move = captor.getValue();
        assertNull(move.getBatchNo());
        assertNull(move.getForceBatch());
        assertEquals(0, new BigDecimal("-2.00").compareTo(move.getChangeQty()));
        assertEquals(PRODUCT_ID, move.getProductId());
        assertEquals(StatusEnum.WmsChangeType.INBOUND_CANCEL_OUT.getValue(), move.getChangeType());
    }

    /**
     * 当初没有原流水、补进未分批库存行的部分没有补货凭证，按请求量减去已回冲批次后的差额出库
     */
    @Test
    void reverseShouldFefoPortionWithoutOriginalLogs() {
        when(restoreActionMapper.selectByActionKey(ACTION_KEY))
                .thenReturn(action(new BigDecimal("1.00")));
        when(inventoryLogMapper.selectRestoreLogsForUpdate(ACTION_ID, "sale_return_order", 910L, 911L))
                .thenReturn(List.of(restoreLog(201L, "B1", 101L, "1.00")));
        when(inventoryLogMapper.decreaseRestoredQty(any(), any())).thenReturn(1);
        when(inventoryMovementSupport.availableQty(WAREHOUSE_ID, PRODUCT_ID, "B1"))
                .thenReturn(new BigDecimal("1.00"));

        stockRestoreSupport.reverseRestore(reverseCmd("2.00"));

        ArgumentCaptor<WmsInventoryMoveDTO> captor = ArgumentCaptor.forClass(WmsInventoryMoveDTO.class);
        verify(inventoryMovementSupport, times(2)).move(captor.capture());
        List<WmsInventoryMoveDTO> moves = captor.getAllValues();
        assertEquals("B1", moves.get(0).getBatchNo());
        assertEquals(0, new BigDecimal("-1.00").compareTo(moves.get(0).getChangeQty()));
        assertNull(moves.get(1).getBatchNo());
        assertEquals(0, new BigDecimal("-1.00").compareTo(moves.get(1).getChangeQty()));
    }

    @Test
    void reverseShouldFailWhenQuotaChanged() {
        when(restoreActionMapper.selectByActionKey(ACTION_KEY))
                .thenReturn(action(new BigDecimal("2.00")));
        when(inventoryLogMapper.selectRestoreLogsForUpdate(ACTION_ID, "sale_return_order", 910L, 911L))
                .thenReturn(List.of(restoreLog(201L, "B1", 101L, "2.00")));
        when(inventoryLogMapper.decreaseRestoredQty(any(), any())).thenReturn(0);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> stockRestoreSupport.reverseRestore(reverseCmd("2.00")));

        assertEquals("STOCK_RESTORE_CONFLICT", exception.getErrorCode());
        verifyNoInteractions(inventoryMovementSupport);
    }

    @Test
    void reverseShouldSkipNonPositiveRequest() {
        stockRestoreSupport.reverseRestore(reverseCmd("0"));

        verifyNoInteractions(restoreActionMapper);
        verifyNoInteractions(inventoryLogMapper);
        verifyNoInteractions(inventoryMovementSupport);
    }

    private WmsStockRestoreDTO cmd(String qty) {
        return WmsStockRestoreDTO.builder()
                .warehouseId(WAREHOUSE_ID)
                .storeId(STORE_ID)
                .productId(PRODUCT_ID)
                .productCode("P21")
                .productName("商品21")
                .specification("规格")
                .unit("斤")
                .changeType(StatusEnum.WmsChangeType.SALES_RETURN_IN.getValue())
                .unitCost(new BigDecimal("1.5000"))
                .originSourceType("sale_order")
                .originSourceId(900L)
                .originSourceItemId(901L)
                .restoreSourceType("sale_return_order")
                .restoreSourceId(910L)
                .restoreSourceNo("SR-1")
                .restoreSourceItemId(911L)
                .actionKey(ACTION_KEY)
                .requestedQty(new BigDecimal(qty))
                .operatorId(7L)
                .operatorName("店员")
                .operateTime(LocalDateTime.of(2026, 12, 13, 10, 0))
                .build();
    }

    private WmsStockRestoreDTO reverseCmd(String qty) {
        return WmsStockRestoreDTO.builder()
                .warehouseId(WAREHOUSE_ID)
                .storeId(STORE_ID)
                .productId(PRODUCT_ID)
                .productCode("P21")
                .productName("商品21")
                .specification("规格")
                .unit("斤")
                .changeType(StatusEnum.WmsChangeType.INBOUND_CANCEL_OUT.getValue())
                .restoreSourceType("sale_return_order")
                .restoreSourceId(910L)
                .restoreSourceNo("SR-1")
                .restoreSourceItemId(911L)
                .actionKey(ACTION_KEY)
                .requestedQty(new BigDecimal(qty))
                .operatorId(7L)
                .operatorName("店员")
                .operateTime(LocalDateTime.of(2026, 12, 13, 10, 0))
                .build();
    }

    private WmsStockRestoreAction action(BigDecimal restoredQty) {
        WmsStockRestoreAction action = new WmsStockRestoreAction();
        action.setId(ACTION_ID);
        action.setActionKey(ACTION_KEY);
        action.setSourceType("sale_return_order");
        action.setSourceId(910L);
        action.setSourceItemId(911L);
        action.setRequestedQty(new BigDecimal("2.00"));
        action.setRestoredQty(restoredQty);
        return action;
    }

    private WmsInventoryLog originLog(Long id, String batchNo, String changeQty, String restoredQty,
                                      String unitCost, LocalDate expiryDate) {
        WmsInventoryLog log = new WmsInventoryLog();
        log.setId(id);
        log.setWarehouseId(WAREHOUSE_ID);
        log.setStoreId(STORE_ID);
        log.setProductId(PRODUCT_ID);
        log.setProductCode("P21");
        log.setProductName("商品21");
        log.setUnit("斤");
        log.setBatchNo(batchNo);
        log.setChangeType(StatusEnum.WmsChangeType.SALES_OUT.getValue());
        log.setChangeQty(new BigDecimal(changeQty));
        log.setUnitCost(new BigDecimal(unitCost));
        log.setRestoredQty(new BigDecimal(restoredQty));
        log.setSourceType("sale_order");
        log.setSourceId(900L);
        log.setSourceItemId(901L);
        log.setExpiryDate(expiryDate);
        return log;
    }

    private WmsInventoryLog restoreLog(Long id, String batchNo, Long originalLogId, String changeQty) {
        WmsInventoryLog log = new WmsInventoryLog();
        log.setId(id);
        log.setBatchNo(batchNo);
        log.setOriginalLogId(originalLogId);
        log.setRestoreActionId(ACTION_ID);
        log.setProductId(PRODUCT_ID);
        log.setProductCode("P21");
        log.setProductName("商品21");
        log.setUnit("斤");
        log.setChangeQty(new BigDecimal(changeQty));
        return log;
    }
}
