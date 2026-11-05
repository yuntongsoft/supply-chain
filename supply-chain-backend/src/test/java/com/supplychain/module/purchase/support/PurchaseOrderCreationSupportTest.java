package com.supplychain.module.purchase.support;

import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.util.LoginUserUtil;
import com.supplychain.module.inquiry.entity.InquiryOrder;
import com.supplychain.module.inquiry.entity.InquiryOrderItem;
import com.supplychain.module.inquiry.entity.Quote;
import com.supplychain.module.inquiry.entity.QuoteItem;
import com.supplychain.module.inquiry.mapper.InquiryOrderItemMapper;
import com.supplychain.module.inquiry.mapper.InquiryOrderMapper;
import com.supplychain.module.inquiry.mapper.QuoteItemMapper;
import com.supplychain.module.inquiry.mapper.QuoteMapper;
import com.supplychain.module.inquiry.service.InquiryOrderService;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderFulfillment;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.purchase.entity.PurchaseRequest;
import com.supplychain.module.purchase.entity.PurchaseRequestItem;
import com.supplychain.module.purchase.mapper.PurchaseOrderFulfillmentMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.purchase.mapper.PurchaseRequestItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseRequestMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 择优下单建单主链的单元测试
 */
@ExtendWith(MockitoExtension.class)
class PurchaseOrderCreationSupportTest {

    @Mock
    private PurchaseOrderMapper purchaseOrderMapper;
    @Mock
    private PurchaseOrderItemMapper purchaseOrderItemMapper;
    @Mock
    private PurchaseOrderFulfillmentMapper fulfillmentMapper;
    @Mock
    private QuoteMapper quoteMapper;
    @Mock
    private QuoteItemMapper quoteItemMapper;
    @Mock
    private InquiryOrderMapper inquiryOrderMapper;
    @Mock
    private InquiryOrderItemMapper inquiryOrderItemMapper;
    @Mock
    private PurchaseRequestMapper purchaseRequestMapper;
    @Mock
    private PurchaseRequestItemMapper purchaseRequestItemMapper;
    @Mock
    private InquiryOrderService inquiryOrderService;

    @Test
    void createFromQuotesShouldBuildOrderAndStoreItems() {
        PurchaseOrderCreationSupport support = new PurchaseOrderCreationSupport(
                purchaseOrderMapper, purchaseOrderItemMapper, fulfillmentMapper, quoteMapper, quoteItemMapper,
                inquiryOrderMapper, inquiryOrderItemMapper, purchaseRequestMapper, purchaseRequestItemMapper,
                inquiryOrderService);

        InquiryOrder inquiry = new InquiryOrder();
        inquiry.setId(10L);
        inquiry.setInquiryNo("INQ-1");

        Quote quote = new Quote();
        quote.setId(20L);
        quote.setInquiryId(10L);
        quote.setSupplierId(30L);
        quote.setSupplierName("供应商A");

        QuoteItem quoteItem = new QuoteItem();
        quoteItem.setId(100L);
        quoteItem.setQuoteId(20L);
        quoteItem.setInquiryItemId(200L);
        quoteItem.setUnitPrice(new BigDecimal("8.50"));
        quoteItem.setSubtotal(new BigDecimal("85"));

        InquiryOrderItem inquiryItem = new InquiryOrderItem();
        inquiryItem.setId(200L);
        inquiryItem.setInquiryId(10L);
        inquiryItem.setProductId(300L);
        inquiryItem.setProductName("土豆");
        inquiryItem.setProductCode("P300");
        inquiryItem.setSpecification("500g/袋");
        inquiryItem.setUnit("袋");

        PurchaseRequest requestA = new PurchaseRequest();
        requestA.setId(400L);
        requestA.setStoreId(1L);
        requestA.setStoreName("门店A");
        PurchaseRequest requestB = new PurchaseRequest();
        requestB.setId(401L);
        requestB.setStoreId(2L);
        requestB.setStoreName("门店B");

        PurchaseRequestItem requestItemA = new PurchaseRequestItem();
        requestItemA.setId(500L);
        requestItemA.setRequestId(400L);
        requestItemA.setProductId(300L);
        requestItemA.setQuantity(new BigDecimal("6"));
        PurchaseRequestItem requestItemB = new PurchaseRequestItem();
        requestItemB.setId(501L);
        requestItemB.setRequestId(401L);
        requestItemB.setProductId(300L);
        requestItemB.setQuantity(new BigDecimal("4"));

        when(quoteItemMapper.selectBatchIds(anyCollection())).thenReturn(List.of(quoteItem));
        when(quoteMapper.selectById(20L)).thenReturn(quote);
        when(inquiryOrderMapper.selectById(10L)).thenReturn(inquiry);
        when(inquiryOrderItemMapper.selectList(any())).thenReturn(List.of(inquiryItem));
        when(inquiryOrderItemMapper.selectBatchIds(anyCollection())).thenReturn(List.of(inquiryItem));
        when(purchaseRequestItemMapper.selectList(any())).thenReturn(List.of(requestItemA, requestItemB));
        when(purchaseRequestMapper.selectBatchIds(anyCollection())).thenReturn(List.of(requestA, requestB));
        doAnswer(invocation -> {
            invocation.<PurchaseOrder>getArgument(0).setId(900L);
            return 1;
        }).when(purchaseOrderMapper).insert(any(PurchaseOrder.class));

        try (MockedStatic<LoginUserUtil> loginUser = mockStatic(LoginUserUtil.class)) {
            loginUser.when(LoginUserUtil::getUserId).thenReturn(1L);
            loginUser.when(LoginUserUtil::getUser).thenReturn(null);

            support.createFromQuotes(List.of(100L));
        }

        ArgumentCaptor<PurchaseOrder> orderCaptor = ArgumentCaptor.forClass(PurchaseOrder.class);
        verify(purchaseOrderMapper).insert(orderCaptor.capture());
        PurchaseOrder created = orderCaptor.getValue();
        assertEquals(10L, created.getInquiryId());
        assertEquals(20L, created.getQuoteId());
        assertEquals(30L, created.getSupplierId());
        assertEquals("供应商A", created.getSupplierName());
        assertEquals(StatusEnum.PurchaseOrderStatus.PENDING_DELIVERY.getValue(), created.getStatus());
        assertEquals(0, new BigDecimal("85").compareTo(created.getTotalAmount()));

        ArgumentCaptor<PurchaseOrderItem> itemCaptor = ArgumentCaptor.forClass(PurchaseOrderItem.class);
        verify(purchaseOrderItemMapper, times(2)).insert(itemCaptor.capture());
        List<PurchaseOrderItem> items = itemCaptor.getAllValues();
        Set<Long> storeIds = items.stream().map(PurchaseOrderItem::getStoreId).collect(Collectors.toSet());
        assertEquals(Set.of(1L, 2L), storeIds);
        assertEquals(Set.of(900L), items.stream().map(PurchaseOrderItem::getOrderId).collect(Collectors.toSet()));
        assertEquals(Set.of(100L), items.stream().map(PurchaseOrderItem::getQuoteItemId).collect(Collectors.toSet()));
        BigDecimal itemTotal = items.stream()
                .map(PurchaseOrderItem::getSubtotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(0, new BigDecimal("85").compareTo(itemTotal));

        ArgumentCaptor<PurchaseOrderFulfillment> fulfillmentCaptor =
                ArgumentCaptor.forClass(PurchaseOrderFulfillment.class);
        verify(fulfillmentMapper).insert(fulfillmentCaptor.capture());
        assertEquals(900L, fulfillmentCaptor.getValue().getOrderId());
        assertEquals(StatusEnum.StageStatus.PICKING.getValue(), fulfillmentCaptor.getValue().getStage());

        ArgumentCaptor<InquiryOrder> inquiryCaptor = ArgumentCaptor.forClass(InquiryOrder.class);
        verify(inquiryOrderMapper).updateById(inquiryCaptor.capture());
        assertEquals(StatusEnum.InquiryStatus.COMPLETED.getValue(), inquiryCaptor.getValue().getStatus());

        ArgumentCaptor<Quote> quoteCaptor = ArgumentCaptor.forClass(Quote.class);
        verify(quoteMapper).updateById(quoteCaptor.capture());
        assertEquals(StatusEnum.QuoteStatus.WON.getValue(), quoteCaptor.getValue().getStatus());
    }
}
