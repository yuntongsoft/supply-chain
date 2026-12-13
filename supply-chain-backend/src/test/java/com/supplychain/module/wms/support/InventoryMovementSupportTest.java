package com.supplychain.module.wms.support;

import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.wms.dto.InventoryMoveLine;
import com.supplychain.module.wms.dto.InventoryMoveResult;
import com.supplychain.module.wms.dto.WmsInventoryMoveDTO;
import com.supplychain.module.wms.entity.WmsInventory;
import com.supplychain.module.wms.entity.WmsInventoryLog;
import com.supplychain.module.wms.mapper.WmsInventoryLogMapper;
import com.supplychain.module.wms.mapper.WmsInventoryMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 库存变动入口：按批次移动加权平均、先到期先出、可用量校验与流水成本快照。
 * 断言里的变动量写成 10.00 而不是 10，是台账数量 decimal(10,2) 的口径
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@ExtendWith(MockitoExtension.class)
class InventoryMovementSupportTest {

    private static final Long WAREHOUSE_ID = 10L;
    private static final Long STORE_ID = 5L;
    private static final Long PRODUCT_ID = 100L;

    @Mock
    private WmsInventoryMapper inventoryMapper;
    @Mock
    private WmsInventoryLogMapper inventoryLogMapper;

    @Test
    void firstInboundShouldLandUnitCostAsInventoryAverage() {
        InventoryMovementSupport support = newSupport();
        WmsInventory row = inventory(1L, null, "0", "0", null);
        when(inventoryMapper.selectOne(any())).thenReturn(null);
        when(inventoryMapper.insert(any(WmsInventory.class))).thenReturn(1);
        when(inventoryMapper.selectAllForUpdate(WAREHOUSE_ID, PRODUCT_ID)).thenReturn(List.of(row));
        when(inventoryMapper.addQuantityById(eq(1L), eq(new BigDecimal("10.00")), any())).thenReturn(1);

        BigDecimal afterQty = support.move(cmd("10", "8.5"));

        assertEquals(0, afterQty.compareTo(new BigDecimal("10")));
        verify(inventoryMapper).addQuantityById(1L, new BigDecimal("10.00"), new BigDecimal("8.5000"));
        WmsInventoryLog log = capturedLogs().get(0);
        assertDecimal("8.5", log.getUnitCost());
        assertDecimal("85.00", log.getCostAmount());
    }

    @Test
    void secondInboundShouldWeightByExistingStockAmount() {
        InventoryMovementSupport support = newSupport();
        WmsInventory row = inventory(1L, null, "10", "8", null);
        when(inventoryMapper.selectOne(any())).thenReturn(row);
        when(inventoryMapper.selectAllForUpdate(WAREHOUSE_ID, PRODUCT_ID)).thenReturn(List.of(row));
        when(inventoryMapper.addQuantityById(eq(1L), eq(new BigDecimal("10.00")), any())).thenReturn(1);

        support.move(cmd("10", "10"));

        verify(inventoryMapper).addQuantityById(1L, new BigDecimal("10.00"), new BigDecimal("9.0000"));
        WmsInventoryLog log = capturedLogs().get(0);
        assertDecimal("9", log.getUnitCost());
        assertDecimal("90.00", log.getCostAmount());
    }

    @Test
    void outboundShouldKeepAverageAndLogBeforeCost() {
        InventoryMovementSupport support = newSupport();
        WmsInventory row = inventory(1L, null, "20", "9", null);
        when(inventoryMapper.selectAllForUpdate(WAREHOUSE_ID, PRODUCT_ID)).thenReturn(List.of(row));
        when(inventoryMapper.deductAvailableById(1L, new BigDecimal("-5.00"))).thenReturn(1);

        support.move(cmd("-5", null));

        verify(inventoryMapper).deductAvailableById(1L, new BigDecimal("-5.00"));
        WmsInventoryLog log = capturedLogs().get(0);
        assertDecimal("9", log.getUnitCost());
        assertDecimal("-45.00", log.getCostAmount());
    }

    @Test
    void inboundWithoutPriceShouldKeepCurrentAverage() {
        InventoryMovementSupport support = newSupport();
        WmsInventory row = inventory(1L, null, "10", "8", null);
        when(inventoryMapper.selectOne(any())).thenReturn(row);
        when(inventoryMapper.selectAllForUpdate(WAREHOUSE_ID, PRODUCT_ID)).thenReturn(List.of(row));
        when(inventoryMapper.addQuantityById(eq(1L), eq(new BigDecimal("5.00")), any())).thenReturn(1);

        support.move(cmd("5", null));

        verify(inventoryMapper).addQuantityById(1L, new BigDecimal("5.00"), new BigDecimal("8.0000"));
        WmsInventoryLog log = capturedLogs().get(0);
        assertDecimal("8", log.getUnitCost());
        assertDecimal("40.00", log.getCostAmount());
    }

    @Test
    void outboundShouldConsumeEarlierExpiryFirstAcrossBatches() {
        InventoryMovementSupport support = newSupport();
        WmsInventory late = inventory(1L, "B-LATE", "10", "10", LocalDate.of(2027, 1, 1));
        WmsInventory early = inventory(2L, "B-EARLY", "3", "12", LocalDate.of(2026, 12, 31));
        when(inventoryMapper.selectAllForUpdate(WAREHOUSE_ID, PRODUCT_ID)).thenReturn(List.of(late, early));
        when(inventoryMapper.deductAvailableById(eq(2L), any())).thenReturn(1);
        when(inventoryMapper.deductAvailableById(eq(1L), any())).thenReturn(1);

        InventoryMoveResult result = support.moveWithCost(cmd("-5", null));

        verify(inventoryMapper).deductAvailableById(2L, new BigDecimal("-3.00"));
        verify(inventoryMapper).deductAvailableById(1L, new BigDecimal("-2.00"));
        assertEquals(2, result.getLines().size());
        assertEquals("B-EARLY", result.getLines().get(0).getBatchNo());
        assertEquals("B-LATE", result.getLines().get(1).getBatchNo());
        assertDecimal("8", result.getAfterQty());
        assertDecimal("-56.00", result.getCostAmount());
        assertDecimal("11.2", result.getUnitCost());
    }

    @Test
    void strictBatchShouldDeductOnlyThatBatch() {
        InventoryMovementSupport support = newSupport();
        WmsInventory late = inventory(1L, "B-LATE", "3", "10", LocalDate.of(2027, 1, 1));
        WmsInventory early = inventory(2L, "B-EARLY", "10", "12", LocalDate.of(2026, 12, 31));
        when(inventoryMapper.selectAllForUpdate(WAREHOUSE_ID, PRODUCT_ID)).thenReturn(List.of(late, early));
        when(inventoryMapper.deductAvailableById(eq(1L), any())).thenReturn(1);

        InventoryMoveResult result = support.moveWithCost(WmsInventoryMoveDTO.builder()
                .warehouseId(WAREHOUSE_ID)
                .storeId(STORE_ID)
                .productId(PRODUCT_ID)
                .productName("测试商品")
                .changeType("7")
                .changeQty(new BigDecimal("-2"))
                .batchNo("B-LATE")
                .forceBatch(true)
                .build());

        verify(inventoryMapper).deductAvailableById(1L, new BigDecimal("-2.00"));
        verify(inventoryMapper, never()).deductAvailableById(eq(2L), any());
        assertEquals(1, result.getLines().size());
        assertDecimal("10", result.getLines().get(0).getUnitCost());
    }

    @Test
    void insufficientAvailableShouldRejectBeforeAnyDeduction() {
        InventoryMovementSupport support = newSupport();
        WmsInventory row = inventory(1L, null, "1", "9", null);
        when(inventoryMapper.selectAllForUpdate(WAREHOUSE_ID, PRODUCT_ID)).thenReturn(List.of(row));

        assertThrows(BusinessException.class, () -> support.moveWithCost(cmd("-2", null)));

        verify(inventoryMapper, never()).deductAvailableById(any(), any());
    }

    @Test
    void availableQtyShouldSumOnlyRequestedBatch() {
        InventoryMovementSupport support = newSupport();
        WmsInventory late = inventory(1L, "B-LATE", "10", "10", LocalDate.of(2027, 1, 1));
        WmsInventory early = inventory(2L, "B-EARLY", "3", "12", LocalDate.of(2026, 12, 31));
        when(inventoryMapper.selectAllForUpdate(WAREHOUSE_ID, PRODUCT_ID)).thenReturn(List.of(late, early));

        assertDecimal("3", support.availableQty(WAREHOUSE_ID, PRODUCT_ID, "B-EARLY"));

        verify(inventoryMapper, never()).deductAvailableById(any(), any());
    }

    @Test
    void availableQtyShouldMatchUnbatchedRowAndIgnoreEmptyStock() {
        InventoryMovementSupport support = newSupport();
        WmsInventory blank = inventory(1L, null, "4", "9", null);
        WmsInventory empty = inventory(2L, null, "0", "9", null);
        WmsInventory batched = inventory(3L, "B1", "6", "9", null);
        when(inventoryMapper.selectAllForUpdate(WAREHOUSE_ID, PRODUCT_ID)).thenReturn(List.of(blank, empty, batched));

        assertDecimal("4", support.availableQty(WAREHOUSE_ID, PRODUCT_ID, null));
        assertDecimal("4", support.availableQty(WAREHOUSE_ID, PRODUCT_ID, ""));
    }

    @Test
    void availableQtyShouldReturnZeroWhenNoRowMatches() {
        InventoryMovementSupport support = newSupport();
        when(inventoryMapper.selectAllForUpdate(WAREHOUSE_ID, PRODUCT_ID)).thenReturn(List.of());

        assertDecimal("0", support.availableQty(WAREHOUSE_ID, PRODUCT_ID, "B-GONE"));
    }

    @Test
    void realOutboundLogShouldRegisterRestoreQuota() {
        InventoryMovementSupport support = newSupport();
        WmsInventory row = inventory(1L, "B1", "10", "9", null);
        when(inventoryMapper.selectAllForUpdate(WAREHOUSE_ID, PRODUCT_ID)).thenReturn(List.of(row));
        when(inventoryMapper.deductAvailableById(eq(1L), any())).thenReturn(1);

        support.moveWithCost(WmsInventoryMoveDTO.builder()
                .warehouseId(WAREHOUSE_ID)
                .storeId(STORE_ID)
                .productId(PRODUCT_ID)
                .productName("测试商品")
                .changeType("7")
                .changeQty(new BigDecimal("-2"))
                .sourceItemId(77L)
                .build());

        WmsInventoryLog log = capturedLogs().get(0);
        assertEquals(77L, log.getSourceItemId());
        assertDecimal("0", log.getRestoredQty());
        assertEquals("B1", log.getBatchNo());
    }

    @Test
    void planFefoShouldAllocateAcrossBatchesWithoutTouchingStock() {
        InventoryMovementSupport support = newSupport();
        WmsInventory blank = inventory(1L, null, "4", "5", null);
        WmsInventory late = inventory(2L, "B-LATE", "10", "6", LocalDate.of(2027, 6, 1));
        WmsInventory early = inventory(3L, "B-EARLY", "3", "7", LocalDate.of(2026, 12, 31));
        early.setProductionDate(LocalDate.of(2026, 6, 1));
        early.setSupplierId(88L);
        when(inventoryMapper.selectList(any())).thenReturn(List.of(late, early, blank));

        List<InventoryMoveLine> lines = support.planFefo(WAREHOUSE_ID, PRODUCT_ID, "测试商品",
                new BigDecimal("9"));

        // 有效期最早的先扣，扣满即止，未分批行没有有效期所以排在最后且本次未用到
        assertEquals(2, lines.size());
        assertEquals("B-EARLY", lines.get(0).getBatchNo());
        assertDecimal("-3", lines.get(0).getChangeQty());
        assertDecimal("7", lines.get(0).getUnitCost());
        assertEquals(LocalDate.of(2026, 6, 1), lines.get(0).getProductionDate());
        assertEquals(LocalDate.of(2026, 12, 31), lines.get(0).getExpiryDate());
        assertEquals(88L, lines.get(0).getSupplierId());
        assertDecimal("0", lines.get(0).getAfterQty());
        assertEquals("B-LATE", lines.get(1).getBatchNo());
        assertDecimal("-6", lines.get(1).getChangeQty());
        assertDecimal("4", lines.get(1).getAfterQty());
        // 预排只读：不加锁、不改库存、不写流水
        verify(inventoryMapper, never()).deductAvailableById(any(), any());
        verify(inventoryMapper, never()).addQuantityById(any(), any(), any());
    }

    @Test
    void planFefoShouldRejectWhenAvailableNotEnoughAndSkipNonPositive() {
        InventoryMovementSupport support = newSupport();
        WmsInventory row = inventory(1L, "B1", "2", "9", null);
        when(inventoryMapper.selectList(any())).thenReturn(List.of(row));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> support.planFefo(WAREHOUSE_ID, PRODUCT_ID, "测试商品", new BigDecimal("3")));
        assertEquals("INSUFFICIENT_STOCK", exception.getErrorCode());

        assertTrue(support.planFefo(WAREHOUSE_ID, PRODUCT_ID, "测试商品", BigDecimal.ZERO).isEmpty());
        verify(inventoryMapper, never()).deductAvailableById(any(), any());
    }

    private InventoryMovementSupport newSupport() {
        return new InventoryMovementSupport(inventoryMapper, inventoryLogMapper);
    }

    private WmsInventory inventory(Long id, String batchNo, String quantity, String unitCost, LocalDate expiry) {
        WmsInventory inventory = new WmsInventory();
        inventory.setId(id);
        inventory.setWarehouseId(WAREHOUSE_ID);
        inventory.setStoreId(STORE_ID);
        inventory.setProductId(PRODUCT_ID);
        inventory.setBatchNo(batchNo);
        inventory.setProductName("测试商品");
        inventory.setQuantity(new BigDecimal(quantity));
        inventory.setLockedQty(BigDecimal.ZERO);
        inventory.setAvailableQty(new BigDecimal(quantity));
        inventory.setUnitCost(new BigDecimal(unitCost));
        inventory.setExpiryDate(expiry);
        return inventory;
    }

    private WmsInventoryMoveDTO cmd(String changeQty, String unitCost) {
        return WmsInventoryMoveDTO.builder()
                .warehouseId(WAREHOUSE_ID)
                .storeId(STORE_ID)
                .productId(PRODUCT_ID)
                .productName("测试商品")
                .changeType(changeQty.startsWith("-") ? "7" : "1")
                .changeQty(new BigDecimal(changeQty))
                .unitCost(unitCost == null ? null : new BigDecimal(unitCost))
                .build();
    }

    private List<WmsInventoryLog> capturedLogs() {
        ArgumentCaptor<WmsInventoryLog> captor = ArgumentCaptor.forClass(WmsInventoryLog.class);
        verify(inventoryLogMapper, org.mockito.Mockito.atLeastOnce()).insert(captor.capture());
        return captor.getAllValues();
    }

    private void assertDecimal(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual),
                () -> "expected " + expected + " but was " + actual);
    }
}
