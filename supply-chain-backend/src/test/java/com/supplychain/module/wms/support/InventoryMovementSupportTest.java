package com.supplychain.module.wms.support;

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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 库存变动入口的成本落账：移动加权平均、出库取变动前均价、流水成本快照。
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
        when(inventoryMapper.selectOne(any())).thenReturn(null);
        when(inventoryMapper.insert(any(WmsInventory.class))).thenReturn(1);
        when(inventoryMapper.selectForUpdate(WAREHOUSE_ID, PRODUCT_ID)).thenReturn(inventory("0", "0"));
        when(inventoryMapper.updateQuantityAndCostIfEnough(eq(WAREHOUSE_ID), eq(PRODUCT_ID),
                eq(new BigDecimal("10.00")), any())).thenReturn(1);

        BigDecimal afterQty = support.move(cmd("10", "8.5"));

        assertEquals(0, afterQty.compareTo(new BigDecimal("10")));
        verify(inventoryMapper).updateQuantityAndCostIfEnough(WAREHOUSE_ID, PRODUCT_ID,
                new BigDecimal("10.00"), new BigDecimal("8.5000"));
        WmsInventoryLog log = capturedLog();
        assertDecimal("8.5", log.getUnitCost());
        assertDecimal("85.00", log.getCostAmount());
    }

    @Test
    void secondInboundShouldWeightByExistingStockAmount() {
        InventoryMovementSupport support = newSupport();
        when(inventoryMapper.selectOne(any())).thenReturn(inventory("10", "8"));
        when(inventoryMapper.selectForUpdate(WAREHOUSE_ID, PRODUCT_ID)).thenReturn(inventory("10", "8"));
        when(inventoryMapper.updateQuantityAndCostIfEnough(eq(WAREHOUSE_ID), eq(PRODUCT_ID),
                eq(new BigDecimal("10.00")), any())).thenReturn(1);

        support.move(cmd("10", "10"));

        verify(inventoryMapper).updateQuantityAndCostIfEnough(WAREHOUSE_ID, PRODUCT_ID,
                new BigDecimal("10.00"), new BigDecimal("9.0000"));
        WmsInventoryLog log = capturedLog();
        assertDecimal("9", log.getUnitCost());
        assertDecimal("90.00", log.getCostAmount());
    }

    @Test
    void outboundShouldKeepAverageAndLogBeforeCost() {
        InventoryMovementSupport support = newSupport();
        when(inventoryMapper.selectOne(any())).thenReturn(inventory("20", "9"));
        when(inventoryMapper.selectForUpdate(WAREHOUSE_ID, PRODUCT_ID)).thenReturn(inventory("20", "9"));
        when(inventoryMapper.updateQuantityAndCostIfEnough(eq(WAREHOUSE_ID), eq(PRODUCT_ID),
                eq(new BigDecimal("-5.00")), any())).thenReturn(1);

        support.move(cmd("-5", null));

        verify(inventoryMapper).updateQuantityAndCostIfEnough(WAREHOUSE_ID, PRODUCT_ID,
                new BigDecimal("-5.00"), new BigDecimal("9.0000"));
        WmsInventoryLog log = capturedLog();
        assertDecimal("9", log.getUnitCost());
        assertDecimal("-45.00", log.getCostAmount());
    }

    @Test
    void inboundWithoutPriceShouldKeepCurrentAverage() {
        InventoryMovementSupport support = newSupport();
        when(inventoryMapper.selectOne(any())).thenReturn(inventory("10", "8"));
        when(inventoryMapper.selectForUpdate(WAREHOUSE_ID, PRODUCT_ID)).thenReturn(inventory("10", "8"));
        when(inventoryMapper.updateQuantityAndCostIfEnough(eq(WAREHOUSE_ID), eq(PRODUCT_ID),
                eq(new BigDecimal("5.00")), any())).thenReturn(1);

        support.move(cmd("5", null));

        verify(inventoryMapper).updateQuantityAndCostIfEnough(WAREHOUSE_ID, PRODUCT_ID,
                new BigDecimal("5.00"), new BigDecimal("8.0000"));
        WmsInventoryLog log = capturedLog();
        assertDecimal("8", log.getUnitCost());
        assertDecimal("40.00", log.getCostAmount());
    }

    private InventoryMovementSupport newSupport() {
        return new InventoryMovementSupport(inventoryMapper, inventoryLogMapper);
    }

    private WmsInventory inventory(String quantity, String unitCost) {
        WmsInventory inventory = new WmsInventory();
        inventory.setWarehouseId(WAREHOUSE_ID);
        inventory.setStoreId(STORE_ID);
        inventory.setProductId(PRODUCT_ID);
        inventory.setProductName("测试商品");
        inventory.setQuantity(new BigDecimal(quantity));
        inventory.setLockedQty(BigDecimal.ZERO);
        inventory.setUnitCost(new BigDecimal(unitCost));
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

    private WmsInventoryLog capturedLog() {
        ArgumentCaptor<WmsInventoryLog> captor = ArgumentCaptor.forClass(WmsInventoryLog.class);
        verify(inventoryLogMapper).insert(captor.capture());
        return captor.getValue();
    }

    private void assertDecimal(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual),
                () -> "expected " + expected + " but was " + actual);
    }
}
