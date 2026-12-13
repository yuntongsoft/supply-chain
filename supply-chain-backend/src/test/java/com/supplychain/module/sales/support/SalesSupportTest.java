package com.supplychain.module.sales.support;

import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.sales.entity.SaleOrder;
import com.supplychain.module.sales.entity.SaleOrderItem;
import com.supplychain.module.sales.entity.SaleReturnItem;
import com.supplychain.module.sales.entity.SaleReturnOrder;
import com.supplychain.module.wms.dto.InventoryMoveResult;
import com.supplychain.module.wms.dto.WmsInventoryMoveDTO;
import com.supplychain.module.wms.support.InventoryMovementSupport;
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
import static org.mockito.Mockito.when;

/**
 * 销售流水翻译：出库挂销售明细键以便按原批次回补，回补方向不登记恢复额度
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
     * 退货入库是回补方向，不能挂 source_item_id：
     * 挂了会像真实出库一样登记恢复额度，后续再退就能重复恢复
     */
    @Test
    void moveSaleReturnShouldNotTagSourceItem() {
        SaleReturnOrder order = new SaleReturnOrder();
        order.setId(910L);
        order.setStoreId(STORE_ID);
        order.setReturnNo("SR-1");
        SaleReturnItem item = new SaleReturnItem();
        item.setProductId(21L);
        item.setQty(new BigDecimal("1.00"));
        item.setCostUnit(new BigDecimal("3.0000"));

        salesSupport.moveSaleReturn(WAREHOUSE_ID, order, item, 7L, "店员");

        ArgumentCaptor<WmsInventoryMoveDTO> captor = ArgumentCaptor.forClass(WmsInventoryMoveDTO.class);
        verify(inventoryMovementSupport).move(captor.capture());
        WmsInventoryMoveDTO move = captor.getValue();
        assertNull(move.getSourceItemId());
        assertEquals(StatusEnum.WmsChangeType.SALES_RETURN_IN.getValue(), move.getChangeType());
        assertEquals(0, new BigDecimal("1.00").compareTo(move.getChangeQty()));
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
