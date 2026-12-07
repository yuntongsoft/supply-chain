package com.supplychain.module.purchase.support;

import com.supplychain.common.enums.InquiryModeEnum;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.util.DistributedLock;
import com.supplychain.module.inquiry.dto.QuoteDTO;
import com.supplychain.module.inquiry.dto.QuoteItemDTO;
import com.supplychain.module.inquiry.entity.InquiryOrder;
import com.supplychain.module.inquiry.entity.InquiryOrderItem;
import com.supplychain.module.inquiry.entity.QuoteItem;
import com.supplychain.module.inquiry.mapper.InquiryOrderItemMapper;
import com.supplychain.module.inquiry.mapper.InquiryOrderMapper;
import com.supplychain.module.inquiry.mapper.QuoteItemMapper;
import com.supplychain.module.inquiry.mapper.QuoteMapper;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.purchase.vo.DirectPurchaseOrderCreateVO;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.mapper.StoreMapper;
import com.supplychain.module.supplier.service.SupplierManagementService;
import com.supplychain.module.system.service.SysNotificationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 直接询价建单主链的单元测试
 */
@ExtendWith(MockitoExtension.class)
class DirectPurchaseOrderCreatorTest {

    @Mock
    private PurchaseOrderMapper purchaseOrderMapper;
    @Mock
    private PurchaseOrderItemMapper purchaseOrderItemMapper;
    @Mock
    private QuoteMapper quoteMapper;
    @Mock
    private QuoteItemMapper quoteItemMapper;
    @Mock
    private InquiryOrderMapper inquiryOrderMapper;
    @Mock
    private InquiryOrderItemMapper inquiryOrderItemMapper;
    @Mock
    private StoreMapper storeMapper;
    @Mock
    private SupplierManagementService supplierManagementService;
    @Mock
    private SysNotificationService sysNotificationService;
    @Mock
    private DistributedLock distributedLock;
    @Mock
    private PurchaseOrderCreationSupport creationSupport;
    @Mock
    private TransactionTemplate transactionTemplate;

    @Test
    void createFromDirectInquiryShouldBuildOrderFromStoreQuantities() {
        DirectPurchaseOrderCreator creator = new DirectPurchaseOrderCreator(
                purchaseOrderMapper, purchaseOrderItemMapper, quoteMapper, quoteItemMapper,
                inquiryOrderMapper, inquiryOrderItemMapper, storeMapper, supplierManagementService,
                sysNotificationService, distributedLock, creationSupport, transactionTemplate);
        doAnswer(invocation -> {
            Consumer<TransactionStatus> callback = invocation.getArgument(0);
            callback.accept(null);
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());

        DirectPurchaseOrderCreateVO vo = new DirectPurchaseOrderCreateVO();
        vo.setInquiryId(10L);
        vo.setDeliveryMode(1);
        vo.setCrossDock(1);
        DirectPurchaseOrderCreateVO.StoreQuantityItem storeQuantity =
                new DirectPurchaseOrderCreateVO.StoreQuantityItem();
        storeQuantity.setQuoteItemId(100L);
        storeQuantity.setStoreId(1L);
        storeQuantity.setQuantity(new BigDecimal("10"));
        vo.setStoreQuantities(List.of(storeQuantity));

        InquiryOrder inquiry = new InquiryOrder();
        inquiry.setId(10L);
        inquiry.setInquiryNo("INQ-1");
        inquiry.setInquiryMode(InquiryModeEnum.DIRECT.getCode());

        QuoteItemDTO wonItem = new QuoteItemDTO();
        wonItem.setId(100L);
        wonItem.setInquiryItemId(200L);
        wonItem.setProductId(300L);
        wonItem.setProductName("土豆");
        wonItem.setUnitPrice(new BigDecimal("8.50"));
        wonItem.setMaxSupplyQuantity(new BigDecimal("100"));
        wonItem.setStatus(StatusEnum.QuoteStatus.WON.getValue());

        QuoteDTO quote = new QuoteDTO();
        quote.setId(20L);
        quote.setSupplierId(30L);
        quote.setSupplierName("供应商A");
        quote.setItems(List.of(wonItem));

        Store store = new Store();
        store.setId(1L);
        store.setStoreName("门店A");
        store.setAddress("门店A地址");

        InquiryOrderItem inquiryItem = new InquiryOrderItem();
        inquiryItem.setId(200L);
        inquiryItem.setProductName("土豆");
        inquiryItem.setProductCode("P300");
        inquiryItem.setSpecification("500g/袋");
        inquiryItem.setUnit("袋");

        doAnswer(invocation -> {
            Runnable action = invocation.getArgument(2);
            action.run();
            return null;
        }).when(distributedLock).executeWithLock(anyString(), anyString(), any(Runnable.class));
        when(creationSupport.validateInquiryExists(10L)).thenReturn(inquiry);
        when(purchaseOrderMapper.selectCount(any())).thenReturn(0L);
        when(quoteMapper.selectByInquiryId(10L)).thenReturn(List.of(quote));
        when(storeMapper.selectBatchIds(anyCollection())).thenReturn(List.of(store));
        when(inquiryOrderItemMapper.selectBatchIds(anyCollection())).thenReturn(List.of(inquiryItem));
        when(quoteItemMapper.updateById(any(QuoteItem.class))).thenReturn(1);
        doAnswer(invocation -> {
            invocation.<PurchaseOrder>getArgument(0).setId(900L);
            return 1;
        }).when(purchaseOrderMapper).insert(any(PurchaseOrder.class));

        creator.createFromDirectInquiry(vo);

        verify(distributedLock).executeWithLock(eq("purchase_order:direct_create:10"), anyString(), any(Runnable.class));

        ArgumentCaptor<PurchaseOrder> orderCaptor = ArgumentCaptor.forClass(PurchaseOrder.class);
        verify(purchaseOrderMapper).insert(orderCaptor.capture());
        PurchaseOrder created = orderCaptor.getValue();
        assertEquals(10L, created.getInquiryId());
        assertEquals(20L, created.getQuoteId());
        assertEquals(30L, created.getSupplierId());
        assertEquals(StatusEnum.PurchaseOrderStatus.PENDING_DELIVERY.getValue(), created.getStatus());
        assertEquals(Integer.valueOf(1), created.getDeliveryMode());
        assertEquals(Integer.valueOf(1), created.getCrossDock());
        assertEquals(0, new BigDecimal("85").compareTo(created.getTotalAmount()));

        ArgumentCaptor<PurchaseOrderItem> itemCaptor = ArgumentCaptor.forClass(PurchaseOrderItem.class);
        verify(purchaseOrderItemMapper).insert(itemCaptor.capture());
        PurchaseOrderItem createdItem = itemCaptor.getValue();
        assertEquals(900L, createdItem.getOrderId());
        assertEquals(1L, createdItem.getStoreId());
        assertEquals("门店A", createdItem.getStoreName());
        assertEquals("门店A地址", createdItem.getStoreAddress());
        assertEquals("土豆", createdItem.getProductName());
        assertEquals(0, new BigDecimal("10").compareTo(createdItem.getQuantity()));
        assertEquals(0, new BigDecimal("8.50").compareTo(createdItem.getUnitPrice()));
        assertEquals(0, new BigDecimal("85.00").compareTo(createdItem.getSubtotal()));
        assertEquals(StatusEnum.PickingStatus.UNPICKED.getValue(), createdItem.getPickingStatus());

        ArgumentCaptor<QuoteItem> quoteItemCaptor = ArgumentCaptor.forClass(QuoteItem.class);
        verify(quoteItemMapper).updateById(quoteItemCaptor.capture());
        QuoteItem allocationUpdate = quoteItemCaptor.getValue();
        assertEquals(100L, allocationUpdate.getId());
        assertEquals(0, new BigDecimal("10").compareTo(allocationUpdate.getPurchaseQuantity()));
        assertEquals(0, new BigDecimal("85").compareTo(allocationUpdate.getSubtotal()));
        assertTrue(allocationUpdate.getStoreAllocations().contains("\"storeId\":1"));

        ArgumentCaptor<InquiryOrder> inquiryCaptor = ArgumentCaptor.forClass(InquiryOrder.class);
        verify(inquiryOrderMapper).updateById(inquiryCaptor.capture());
        assertEquals(StatusEnum.InquiryStatus.COMPLETED.getValue(), inquiryCaptor.getValue().getStatus());

        ArgumentCaptor<InquiryOrderItem> inquiryItemCaptor = ArgumentCaptor.forClass(InquiryOrderItem.class);
        verify(inquiryOrderItemMapper).updateById(inquiryItemCaptor.capture());
        assertEquals(200L, inquiryItemCaptor.getValue().getId());
        assertEquals(0, new BigDecimal("10").compareTo(inquiryItemCaptor.getValue().getQuantity()));

        verify(creationSupport).createFulfillmentRecord(900L);
        // 串联投递在建单事务内落 outbox 行，调用留到提交后，所以这里只会看到一次 enqueue
        verify(creationSupport).chainPurchaseDraft(same(created));
        verify(supplierManagementService).recalculateSupplierStats(30L);
        verify(sysNotificationService).notifyBidWon(30L, "INQ-1");
        verify(sysNotificationService).notifyPoCreated(anyLong(), any(String.class));
    }
}
