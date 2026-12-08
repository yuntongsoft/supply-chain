package com.supplychain.module.inquiry.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.inquiry.entity.InquiryOrderItem;
import com.supplychain.module.inquiry.entity.QuoteItem;
import com.supplychain.module.inquiry.mapper.InquiryOrderItemMapper;
import com.supplychain.module.inquiry.mapper.QuoteItemMapper;
import com.supplychain.module.inquiry.vo.QuoteItemStoreAllocationVO;
import com.supplychain.module.purchase.entity.DemandAggregateItem;
import com.supplychain.module.purchase.mapper.DemandAggregateItemMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 评标门店分配以「总需求 − 已直接采购量」为分母的回归测试
 *
 * @author supply-chain
 * @since 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
class InquiryStoreAllocationSupportTest {

    private static final long QUOTE_ITEM_ID = 100L;
    private static final long INQUIRY_ITEM_ID = 200L;

    @Mock
    private QuoteItemMapper quoteItemMapper;
    @Mock
    private InquiryOrderItemMapper inquiryOrderItemMapper;
    @Mock
    private DemandAggregateItemMapper demandAggregateItemMapper;

    private InquiryStoreAllocationSupport support;

    @BeforeEach
    void setUp() {
        support = new InquiryStoreAllocationSupport(quoteItemMapper, inquiryOrderItemMapper,
                demandAggregateItemMapper);
    }

    @Test
    void autoAllocateSharesOnlyTheDemandLeftAfterDirectPurchase() {
        givenDemand(demand(501L, 1L, "60", "40"), demand(502L, 2L, "40", "0"));
        when(quoteItemMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of());

        List<QuoteItemStoreAllocationVO.StoreAllocation> allocated = support.autoAllocateStores(QUOTE_ITEM_ID);

        // 门店1 的 60 里有 40 被直采买走，比例分配的分母只能是剩下的 20
        assertEquals(0, new BigDecimal("20").compareTo(allocated.get(0).getDemandQuantity()));
        assertEquals(0, new BigDecimal("20").compareTo(allocated.get(0).getQuantity()));
        assertEquals(0, new BigDecimal("40").compareTo(allocated.get(1).getDemandQuantity()));
        assertEquals(0, new BigDecimal("40").compareTo(allocated.get(1).getQuantity()));
    }

    @Test
    void autoAllocateRefusesDemandBoughtUpFully() {
        givenDemand(demand(501L, 1L, "60", "60"));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> support.autoAllocateStores(QUOTE_ITEM_ID));

        assertEquals("TOTAL_DEMAND_ZERO", exception.getErrorCode());
    }

    @Test
    void savedAllocationIsCappedByRemainingDemandNotTotal() {
        givenDemand(demand(501L, 1L, "60", "50"));
        when(quoteItemMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of());

        QuoteItemStoreAllocationVO vo = new QuoteItemStoreAllocationVO();
        vo.setQuoteItemId(QUOTE_ITEM_ID);
        QuoteItemStoreAllocationVO.StoreAllocation allocation = new QuoteItemStoreAllocationVO.StoreAllocation();
        allocation.setStoreId(1L);
        // 前端按 60 的要货量提交，服务端汇总的剩余只有 10
        allocation.setDemandQuantity(new BigDecimal("60"));
        allocation.setQuantity(new BigDecimal("20"));
        vo.setStoreAllocations(List.of(allocation));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> support.updateQuoteItemStoreAllocation(vo));

        assertEquals("ALLOCATION_EXCEEDS_STORE_DEMAND", exception.getErrorCode());
        assertTrue(exception.getMessage().contains("10.00"));
        verify(quoteItemMapper, never()).updateById(any(QuoteItem.class));
    }

    private void givenDemand(DemandAggregateItem... items) {
        QuoteItem quoteItem = new QuoteItem();
        quoteItem.setId(QUOTE_ITEM_ID);
        quoteItem.setInquiryItemId(INQUIRY_ITEM_ID);
        quoteItem.setProductId(300L);
        quoteItem.setProductName("土豆");
        quoteItem.setMaxSupplyQuantity(new BigDecimal("100"));
        when(quoteItemMapper.selectById(QUOTE_ITEM_ID)).thenReturn(quoteItem);

        InquiryOrderItem inquiryItem = new InquiryOrderItem();
        inquiryItem.setId(INQUIRY_ITEM_ID);
        inquiryItem.setAggregateItemIds(Arrays.stream(items)
                .map(item -> String.valueOf(item.getId()))
                .collect(Collectors.joining(",", "[", "]")));
        when(inquiryOrderItemMapper.selectById(INQUIRY_ITEM_ID)).thenReturn(inquiryItem);
        when(demandAggregateItemMapper.selectBatchIds(anyCollection())).thenReturn(List.of(items));
    }

    private DemandAggregateItem demand(Long id, Long storeId, String total, String purchased) {
        DemandAggregateItem item = new DemandAggregateItem();
        item.setId(id);
        item.setStoreId(storeId);
        item.setStoreName("门店" + storeId);
        item.setTotalQuantity(new BigDecimal(total));
        item.setPurchasedQuantity(new BigDecimal(purchased));
        item.setInquiryStatus("1");
        return item;
    }
}
