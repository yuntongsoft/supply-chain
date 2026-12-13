package com.supplychain.module.wms.support;

import com.supplychain.module.finance.support.LedgerSupport;
import com.supplychain.module.product.entity.Product;
import com.supplychain.module.product.mapper.ProductMapper;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.store.entity.ReceivingItem;
import com.supplychain.module.store.entity.ReceivingRecord;
import com.supplychain.module.store.mapper.ReceivingItemMapper;
import com.supplychain.module.supplier.entity.Supplier;
import com.supplychain.module.supplier.mapper.SupplierMapper;
import com.supplychain.module.wms.dto.WmsInventoryMoveDTO;
import com.supplychain.module.wms.entity.WmsInboundItem;
import com.supplychain.module.wms.entity.WmsInboundOrder;
import com.supplychain.module.wms.entity.WmsWarehouse;
import com.supplychain.module.wms.mapper.WmsInboundItemMapper;
import com.supplychain.module.wms.mapper.WmsInboundOrderMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 收货入库批次：批次由系统按入库单号生成，生产日期可选，有效期按商品保质期推算
 *
 * @author supply-chain
 * @since 2026-12-13
 */
@ExtendWith(MockitoExtension.class)
class ReceivingInboundSupportTest {

    private static final Long STORE_ID = 5L;
    private static final Long WAREHOUSE_ID = 10L;
    private static final Long SUPPLIER_ID = 9L;
    private static final Long ORDER_ID = 7L;
    private static final Long RECORD_ID = 50L;

    @Mock
    private WmsInboundOrderMapper inboundOrderMapper;
    @Mock
    private WmsInboundItemMapper inboundItemMapper;
    @Mock
    private StoreWarehouseSupport storeWarehouseSupport;
    @Mock
    private InventoryMovementSupport inventoryMovementSupport;
    @Mock
    private SupplierMapper supplierMapper;
    @Mock
    private LedgerSupport ledgerSupport;
    @Mock
    private ProductMapper productMapper;
    @Mock
    private ReceivingItemMapper receivingItemMapper;

    @Test
    void shouldGenerateBatchAndDeriveExpiryFromValidDays() {
        stubCommon();
        when(productMapper.selectBatchIds(anyCollection())).thenReturn(List.of(
                product(100L, 30), product(200L, null)));

        ReceivingItem dated = receivingItem(901L, 701L, 100L, "2", "0.5",
                LocalDate.of(2026, 12, 1));
        ReceivingItem undated = receivingItem(902L, 702L, 200L, "3", "0", null);

        WmsInboundOrder inbound = create(dated, undated);

        assertEquals(inbound.getInboundNo() + "-1", dated.getBatchNo());
        assertEquals(LocalDate.of(2026, 12, 31), dated.getExpiryDate());
        assertEquals(inbound.getInboundNo() + "-2", undated.getBatchNo());
        assertNull(undated.getExpiryDate());

        List<WmsInboundItem> inboundItems = capturedInboundItems(2);
        assertEquals(inbound.getInboundNo() + "-1", inboundItems.get(0).getBatchNo());
        assertEquals(LocalDate.of(2026, 12, 1), inboundItems.get(0).getProductionDate());
        assertEquals(LocalDate.of(2026, 12, 31), inboundItems.get(0).getExpiryDate());
        assertEquals(inbound.getInboundNo() + "-2", inboundItems.get(1).getBatchNo());
        assertNull(inboundItems.get(1).getProductionDate());
        assertNull(inboundItems.get(1).getExpiryDate());

        List<WmsInventoryMoveDTO> moves = capturedMoves(2);
        assertMove(moves.get(0), 100L, "1.50", inbound.getInboundNo() + "-1",
                LocalDate.of(2026, 12, 31), "10");
        assertMove(moves.get(1), 200L, "3.00", inbound.getInboundNo() + "-2", null, "20");
        verify(receivingItemMapper, times(2)).updateById(any(ReceivingItem.class));
    }

    @Test
    void shouldLeaveExpiryEmptyWhenProductHasNoValidDays() {
        stubCommon();
        when(productMapper.selectBatchIds(anyCollection())).thenReturn(List.of(product(100L, null)));

        ReceivingItem item = receivingItem(901L, 701L, 100L, "2", "0",
                LocalDate.of(2026, 12, 1));

        WmsInboundOrder inbound = create(item);

        assertEquals(inbound.getInboundNo() + "-1", item.getBatchNo());
        assertNull(item.getExpiryDate());
        assertMove(capturedMoves(1).get(0), 100L, "2.00", inbound.getInboundNo() + "-1", null, "10");
    }

    private void stubCommon() {
        when(inboundOrderMapper.selectOne(any())).thenReturn(null);
        when(inboundOrderMapper.insert(any(WmsInboundOrder.class))).thenAnswer(invocation -> {
            invocation.<WmsInboundOrder>getArgument(0).setId(1L);
            return 1;
        });
        WmsWarehouse warehouse = new WmsWarehouse();
        warehouse.setId(WAREHOUSE_ID);
        when(storeWarehouseSupport.ensureWarehouse(STORE_ID)).thenReturn(warehouse);
        Supplier supplier = new Supplier();
        supplier.setId(SUPPLIER_ID);
        supplier.setPaymentTermDays(30);
        when(supplierMapper.selectById(SUPPLIER_ID)).thenReturn(supplier);
    }

    private WmsInboundOrder create(ReceivingItem... items) {
        ReceivingRecord record = new ReceivingRecord();
        record.setId(RECORD_ID);
        record.setStoreId(STORE_ID);
        record.setReceivingTime(LocalDateTime.of(2026, 12, 12, 9, 0));
        record.setOperatorId(3L);
        record.setOperatorName("店长");
        return newSupport().createFromReceiving(record, List.of(items), order(), orderItems());
    }

    private ReceivingInboundSupport newSupport() {
        return new ReceivingInboundSupport(inboundOrderMapper, inboundItemMapper, storeWarehouseSupport,
                inventoryMovementSupport, supplierMapper, ledgerSupport, productMapper, receivingItemMapper);
    }

    private PurchaseOrder order() {
        PurchaseOrder order = new PurchaseOrder();
        order.setId(ORDER_ID);
        order.setOrderNo("PO-1");
        order.setSupplierId(SUPPLIER_ID);
        order.setSupplierName("测试供应商");
        return order;
    }

    private Map<Long, PurchaseOrderItem> orderItems() {
        return Map.of(
                701L, orderItem(701L, 100L, "10"),
                702L, orderItem(702L, 200L, "20"));
    }

    private PurchaseOrderItem orderItem(Long id, Long productId, String unitPrice) {
        PurchaseOrderItem item = new PurchaseOrderItem();
        item.setId(id);
        item.setProductId(productId);
        item.setUnitPrice(new BigDecimal(unitPrice));
        return item;
    }

    private Product product(Long id, Integer validDays) {
        Product product = new Product();
        product.setId(id);
        product.setValidDays(validDays);
        return product;
    }

    private ReceivingItem receivingItem(Long id, Long orderItemId, Long productId, String actual,
                                        String damaged, LocalDate productionDate) {
        ReceivingItem item = new ReceivingItem();
        item.setId(id);
        item.setReceivingId(RECORD_ID);
        item.setOrderItemId(orderItemId);
        item.setProductId(productId);
        item.setProductCode("P" + productId);
        item.setProductName("商品" + productId);
        item.setSpecification("规格");
        item.setUnit("斤");
        item.setOrderedQuantity(new BigDecimal("5"));
        item.setActualQuantity(new BigDecimal(actual));
        item.setDamagedQuantity(new BigDecimal(damaged));
        item.setShortageQuantity(BigDecimal.ZERO);
        item.setProductionDate(productionDate);
        return item;
    }

    private List<WmsInboundItem> capturedInboundItems(int expected) {
        ArgumentCaptor<WmsInboundItem> captor = ArgumentCaptor.forClass(WmsInboundItem.class);
        verify(inboundItemMapper, times(expected)).insert(captor.capture());
        return captor.getAllValues();
    }

    private List<WmsInventoryMoveDTO> capturedMoves(int expected) {
        ArgumentCaptor<WmsInventoryMoveDTO> captor = ArgumentCaptor.forClass(WmsInventoryMoveDTO.class);
        verify(inventoryMovementSupport, times(expected)).move(captor.capture());
        return captor.getAllValues();
    }

    private void assertMove(WmsInventoryMoveDTO move, Long productId, String changeQty, String batchNo,
                            LocalDate expiryDate, String unitCost) {
        assertEquals(productId, move.getProductId());
        assertEquals(WAREHOUSE_ID, move.getWarehouseId());
        assertEquals(STORE_ID, move.getStoreId());
        assertEquals(batchNo, move.getBatchNo());
        assertEquals(expiryDate, move.getExpiryDate());
        assertEquals(SUPPLIER_ID, move.getSupplierId());
        // 入库流水不是真实出库，不能登记恢复额度
        assertNull(move.getSourceItemId());
        assertEquals(0, new BigDecimal(changeQty).compareTo(move.getChangeQty()));
        assertEquals(0, new BigDecimal(unitCost).compareTo(move.getUnitCost()));
    }
}
