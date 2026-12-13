package com.supplychain.module.sales.support;

import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.sales.entity.SaleOrder;
import com.supplychain.module.sales.entity.SaleOrderItem;
import com.supplychain.module.sales.entity.SaleReturnItem;
import com.supplychain.module.sales.entity.SaleReturnOrder;
import com.supplychain.module.wms.dto.InventoryMoveResult;
import com.supplychain.module.wms.dto.WmsInventoryMoveDTO;
import com.supplychain.module.wms.dto.WmsStockRestoreDTO;
import com.supplychain.module.wms.support.InventoryMovementSupport;
import com.supplychain.module.wms.support.WmsStockRestoreSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 销售流水翻译：出库挂销售明细键，退货与作废按原明细回到原批次，退货作废按补回批次再出库
 *
 * @author supply-chain
 * @since 2026-12-13
 */
@ExtendWith(MockitoExtension.class)
class SalesSupportTest {

    private static final Long STORE_ID = 5L;
    private static final Long WAREHOUSE_ID = 10L;
    private static final Long ORDER_ID = 900L;
    private static final Long ITEM_ID = 901L;

    @Mock
    private InventoryMovementSupport inventoryMovementSupport;
    @Mock
    private WmsStockRestoreSupport stockRestoreSupport;

    @InjectMocks
    private SalesSupport salesSupport;

    @Test
    void moveSaleOutShouldTagSourceItemWithNegativeQuantity() {
        InventoryMoveResult expected = InventoryMoveResult.builder().unitCost(new BigDecimal("3.0000")).build();
        when(inventoryMovementSupport.moveWithCost(any())).thenReturn(expected);

        SaleOrder order = saleOrder();
        SaleOrderItem item = saleItem();
        InventoryMoveResult result = salesSupport.moveSaleOut(order, item, 7L, "店员");

        ArgumentCaptor<WmsInventoryMoveDTO> captor = ArgumentCaptor.forClass(WmsInventoryMoveDTO.class);
        verify(inventoryMovementSupport).moveWithCost(captor.capture());
        WmsInventoryMoveDTO move = captor.getValue();
        assertEquals(ITEM_ID, move.getSourceItemId());
        assertEquals(WAREHOUSE_ID, move.getWarehouseId());
        assertEquals(STORE_ID, move.getStoreId());
        assertEquals(21L, move.getProductId());
        assertEquals(StatusEnum.WmsChangeType.SALES_OUT.getValue(), move.getChangeType());
        assertEquals(0, new BigDecimal("-2.00").compareTo(move.getChangeQty()));
        assertEquals(ORDER_ID, move.getSourceId());
        assertEquals("SO-1", move.getSourceNo());
        assertEquals(expected, result);
    }

    /**
     * 退货要回到原销售明细当初消耗的批次：恢复参数必须带上原单与原明细，
     * 动作键按退货明细区分，部分退货各占一个额度
     */
    @Test
    void moveSaleReturnShouldRestoreOriginalSaleItemBatches() {
        SaleReturnOrder order = saleReturnOrder();
        SaleReturnItem item = returnItem();

        salesSupport.moveSaleReturn(WAREHOUSE_ID, order, item, 7L, "店员");

        ArgumentCaptor<WmsStockRestoreDTO> captor = ArgumentCaptor.forClass(WmsStockRestoreDTO.class);
        verify(stockRestoreSupport).restore(captor.capture());
        WmsStockRestoreDTO restore = captor.getValue();
        assertEquals(WAREHOUSE_ID, restore.getWarehouseId());
        assertEquals(STORE_ID, restore.getStoreId());
        assertEquals(SaleConstants.LOG_SOURCE_ORDER, restore.getOriginSourceType());
        assertEquals(ORDER_ID, restore.getOriginSourceId());
        assertEquals(ITEM_ID, restore.getOriginSourceItemId());
        assertEquals(SaleConstants.LOG_SOURCE_RETURN, restore.getRestoreSourceType());
        assertEquals(910L, restore.getRestoreSourceId());
        assertEquals(911L, restore.getRestoreSourceItemId());
        assertEquals("sale_return_order:910:911:return", restore.getActionKey());
        assertEquals(StatusEnum.WmsChangeType.SALES_RETURN_IN.getValue(), restore.getChangeType());
        assertEquals(0, new BigDecimal("1.00").compareTo(restore.getRequestedQty()));
        assertEquals(0, new BigDecimal("3.0000").compareTo(restore.getUnitCost()));
        verifyNoInteractions(inventoryMovementSupport);
    }

    @Test
    void reverseSaleShouldRestoreOriginalSaleItemBatches() {
        SaleOrder order = saleOrder();
        SaleOrderItem item = saleItem();

        salesSupport.reverseSale(order, item, 7L, "店员");

        ArgumentCaptor<WmsStockRestoreDTO> captor = ArgumentCaptor.forClass(WmsStockRestoreDTO.class);
        verify(stockRestoreSupport).restore(captor.capture());
        WmsStockRestoreDTO restore = captor.getValue();
        assertEquals(SaleConstants.LOG_SOURCE_ORDER, restore.getOriginSourceType());
        assertEquals(ORDER_ID, restore.getOriginSourceId());
        assertEquals(ITEM_ID, restore.getOriginSourceItemId());
        assertEquals("sale_order:900:901:cancel", restore.getActionKey());
        assertEquals(StatusEnum.WmsChangeType.OUTBOUND_CANCEL_IN.getValue(), restore.getChangeType());
        assertEquals(0, new BigDecimal("2.00").compareTo(restore.getRequestedQty()));
        // 作废回补沿用当时成本，不传新的成本快照
        assertNull(restore.getUnitCost());
        verifyNoInteractions(inventoryMovementSupport);
    }

    /**
     * 退货作废要用与退货相同的动作键通知恢复服务：按补回的原批次再出库并归还额度，
     * 否则之后作废原销售单会少补回这部分库存
     */
    @Test
    void reverseReturnShouldReverseRestoreWithSameActionKey() {
        SaleReturnOrder order = saleReturnOrder();
        SaleReturnItem item = returnItem();

        salesSupport.reverseReturn(WAREHOUSE_ID, order, item, 7L, "店员");

        ArgumentCaptor<WmsStockRestoreDTO> captor = ArgumentCaptor.forClass(WmsStockRestoreDTO.class);
        verify(stockRestoreSupport).reverseRestore(captor.capture());
        WmsStockRestoreDTO cmd = captor.getValue();
        assertEquals(WAREHOUSE_ID, cmd.getWarehouseId());
        assertEquals(STORE_ID, cmd.getStoreId());
        assertEquals(21L, cmd.getProductId());
        assertEquals(StatusEnum.WmsChangeType.INBOUND_CANCEL_OUT.getValue(), cmd.getChangeType());
        assertEquals(SaleConstants.LOG_SOURCE_RETURN, cmd.getRestoreSourceType());
        assertEquals(910L, cmd.getRestoreSourceId());
        assertEquals("SR-1", cmd.getRestoreSourceNo());
        assertEquals("sale_return_order:910:911:return", cmd.getActionKey());
        assertEquals(0, new BigDecimal("1.00").compareTo(cmd.getRequestedQty()));
        verifyNoInteractions(inventoryMovementSupport);
    }

    private SaleReturnOrder saleReturnOrder() {
        SaleReturnOrder order = new SaleReturnOrder();
        order.setId(910L);
        order.setStoreId(STORE_ID);
        order.setSaleOrderId(ORDER_ID);
        order.setReturnNo("SR-1");
        return order;
    }

    private SaleReturnItem returnItem() {
        SaleReturnItem item = new SaleReturnItem();
        item.setId(911L);
        item.setSaleItemId(ITEM_ID);
        item.setProductId(21L);
        item.setQty(new BigDecimal("1.00"));
        item.setCostUnit(new BigDecimal("3.0000"));
        return item;
    }

    private SaleOrder saleOrder() {
        SaleOrder order = new SaleOrder();
        order.setId(ORDER_ID);
        order.setSaleNo("SO-1");
        order.setStoreId(STORE_ID);
        order.setWarehouseId(WAREHOUSE_ID);
        return order;
    }

    private SaleOrderItem saleItem() {
        SaleOrderItem item = new SaleOrderItem();
        item.setId(ITEM_ID);
        item.setOrderId(ORDER_ID);
        item.setProductId(21L);
        item.setProductCode("P21");
        item.setProductName("商品21");
        item.setQty(new BigDecimal("2.00"));
        return item;
    }
}
