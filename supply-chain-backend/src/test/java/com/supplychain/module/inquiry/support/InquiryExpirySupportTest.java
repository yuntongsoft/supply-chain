package com.supplychain.module.inquiry.support;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.DistributedLock;
import com.supplychain.module.inquiry.entity.InquiryOrder;
import com.supplychain.module.inquiry.entity.Quote;
import com.supplychain.module.inquiry.entity.QuoteItem;
import com.supplychain.module.inquiry.mapper.InquiryOrderMapper;
import com.supplychain.module.inquiry.mapper.QuoteItemMapper;
import com.supplychain.module.inquiry.mapper.QuoteMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 询价单过期处理的单元测试，覆盖已中标跳过与批量状态更新
 */
@ExtendWith(MockitoExtension.class)
class InquiryExpirySupportTest {

    @Mock
    private InquiryOrderMapper inquiryOrderMapper;
    @Mock
    private QuoteMapper quoteMapper;
    @Mock
    private QuoteItemMapper quoteItemMapper;
    @Mock
    private DistributedLock distributedLock;
    @Mock
    private TransactionTemplate transactionTemplate;

    @BeforeAll
    static void installColumnCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, InquiryOrder.class));
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, Quote.class));
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, QuoteItem.class));
    }

    @Test
    void shouldExpireUnawardedInquiryAndSkipAwardedOne() {
        stubLockAndTransaction();

        InquiryOrder unawarded = expiredOrder(11L);
        InquiryOrder awarded = expiredOrder(12L);
        when(inquiryOrderMapper.selectList(any()))
                .thenReturn(new ArrayList<>(List.of(unawarded, awarded)));
        when(quoteMapper.selectList(any())).thenReturn(List.of(quote(501L, 12L), quote(502L, 11L)));
        when(quoteItemMapper.selectList(any())).thenReturn(List.of(wonItem(501L)));

        newSupport().processExpiredInquiries();

        ArgumentCaptor<LambdaUpdateWrapper<InquiryOrder>> inquiryCaptor =
                ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(inquiryOrderMapper).update(any(), inquiryCaptor.capture());
        // 参数表在渲染 SQL 片段时才填充
        inquiryCaptor.getValue().getSqlSegment();
        Collection<Object> inquiryParams = inquiryCaptor.getValue().getParamNameValuePairs().values();
        assertTrue(inquiryParams.contains(11L));
        assertFalse(inquiryParams.contains(12L));
        assertTrue(inquiryParams.contains(StatusEnum.InquiryStatus.EXPIRED.getValue()));

        ArgumentCaptor<LambdaUpdateWrapper<Quote>> quoteCaptor =
                ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(quoteMapper).update(any(), quoteCaptor.capture());
        quoteCaptor.getValue().getSqlSegment();
        Collection<Object> quoteParams = quoteCaptor.getValue().getParamNameValuePairs().values();
        assertTrue(quoteParams.contains(11L));
        assertFalse(quoteParams.contains(12L));
        assertTrue(quoteParams.contains(StatusEnum.QuoteStatus.EXPIRED.getValue()));
    }

    @Test
    void shouldNotExpireWhenAllCandidatesAreAwarded() {
        stubLockAndTransaction();

        when(inquiryOrderMapper.selectList(any()))
                .thenReturn(new ArrayList<>(List.of(expiredOrder(12L))));
        when(quoteMapper.selectList(any())).thenReturn(List.of(quote(501L, 12L)));
        when(quoteItemMapper.selectList(any())).thenReturn(List.of(wonItem(501L)));

        newSupport().processExpiredInquiries();

        verify(inquiryOrderMapper, never()).update(any(), any());
        verify(quoteMapper, never()).update(any(), any());
    }

    @Test
    void shouldSkipWhenAnotherInstanceHoldsLock() {
        when(distributedLock.tryExecuteWithLock(anyString(), any(Runnable.class))).thenReturn(false);

        newSupport().processExpiredInquiries();

        verifyNoInteractions(transactionTemplate, inquiryOrderMapper, quoteMapper, quoteItemMapper);
    }

    @Test
    void expireInquiryShouldRejectCompletedOrder() {
        InquiryOrder completed = new InquiryOrder();
        completed.setId(20L);
        completed.setInquiryNo("INQ20");
        completed.setStatus(StatusEnum.InquiryStatus.COMPLETED.getValue());
        when(inquiryOrderMapper.selectById(20L)).thenReturn(completed);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> newSupport().expireInquiry(20L));

        assertEquals("INVALID_STATUS", exception.getErrorCode());
        verify(inquiryOrderMapper, never()).update(any(), any());
    }

    @Test
    void expireInquiryShouldRejectUnknownOrder() {
        when(inquiryOrderMapper.selectById(21L)).thenReturn(null);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> newSupport().expireInquiry(21L));

        assertEquals("INQUIRY_NOT_FOUND", exception.getErrorCode());
    }

    private InquiryExpirySupport newSupport() {
        return new InquiryExpirySupport(inquiryOrderMapper, quoteMapper, quoteItemMapper,
                distributedLock, transactionTemplate);
    }

    private void stubLockAndTransaction() {
        when(distributedLock.tryExecuteWithLock(anyString(), any(Runnable.class))).thenAnswer(invocation -> {
            invocation.getArgument(1, Runnable.class).run();
            return true;
        });
        doAnswer(invocation -> {
            Consumer<TransactionStatus> action = invocation.getArgument(0);
            action.accept(null);
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());
    }

    private InquiryOrder expiredOrder(Long id) {
        InquiryOrder order = new InquiryOrder();
        order.setId(id);
        order.setInquiryNo("INQ" + id);
        order.setStatus(StatusEnum.InquiryStatus.PENDING_QUOTE.getValue());
        order.setDeadline(LocalDateTime.now().minusHours(1));
        return order;
    }

    private Quote quote(Long id, Long inquiryId) {
        Quote quote = new Quote();
        quote.setId(id);
        quote.setInquiryId(inquiryId);
        quote.setStatus(StatusEnum.QuoteStatus.PENDING_QUOTE.getValue());
        return quote;
    }

    private QuoteItem wonItem(Long quoteId) {
        QuoteItem item = new QuoteItem();
        item.setQuoteId(quoteId);
        item.setStatus(StatusEnum.QuoteStatus.WON.getValue());
        return item;
    }
}