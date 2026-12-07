package com.supplychain.module.purchase.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.supplychain.common.ai.AiAdoptionSupport;
import com.supplychain.common.ai.AiBizType;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.product.entity.Product;
import com.supplychain.module.product.mapper.ProductMapper;
import com.supplychain.module.purchase.dto.ReplenishmentSuggestionStoreDTO;
import com.supplychain.module.purchase.entity.ReplenishmentSuggestion;
import com.supplychain.module.purchase.mapper.ReplenishmentSuggestionMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 门店端建议行的边界：跨门店引用直接拒绝；已处置的行不覆盖首次归属；
 * 撤回/驳回把建议退回待处理并清空 request_id，批量日志只在批内最后一条采纳被撤回时才退回。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
class ReplenishmentSuggestionServiceImplTest {

    private static final long STORE_ID = 1L;
    private static final long OTHER_STORE_ID = 9L;
    private static final long OPERATOR_ID = 8L;
    private static final long REQUEST_ID = 300L;
    private static final long SUGGESTION_ID = 11L;
    private static final long LOG_ID = 77L;

    @Mock
    private ReplenishmentSuggestionMapper suggestionMapper;
    @Mock
    private ProductMapper productMapper;
    @Mock
    private AiAdoptionSupport aiAdoptionSupport;

    private ReplenishmentSuggestionServiceImpl service;

    @BeforeAll
    static void installColumnCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, ReplenishmentSuggestion.class));
    }

    @BeforeEach
    void setUp() {
        service = new ReplenishmentSuggestionServiceImpl(suggestionMapper, productMapper, aiAdoptionSupport);
    }

    @Test
    void foreignSuggestionMustBeRejectedBeforeAnyUpdate() {
        when(suggestionMapper.selectList(any())).thenReturn(List.of(row(SUGGESTION_ID, OTHER_STORE_ID,
                ReplenishmentSuggestion.STATUS_PENDING)));

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.adopt(STORE_ID, OPERATOR_ID, Map.of(100L, SUGGESTION_ID), REQUEST_ID));
        assertEquals("INVALID_SUGGESTION", error.getErrorCode());
        verify(suggestionMapper, never()).update(any(), any());
        verifyNoInteractions(aiAdoptionSupport);
    }

    @Test
    void missingSuggestionMustBeRejectedToo() {
        when(suggestionMapper.selectList(any())).thenReturn(List.of());

        assertThrows(BusinessException.class,
                () -> service.adopt(STORE_ID, OPERATOR_ID, Map.of(100L, SUGGESTION_ID), REQUEST_ID));
        verify(suggestionMapper, never()).update(any(), any());
    }

    @Test
    void pendingSuggestionMustLinkRequestAndAdoptItsBatchLog() {
        when(suggestionMapper.selectList(any())).thenReturn(List.of(row(SUGGESTION_ID, STORE_ID,
                ReplenishmentSuggestion.STATUS_PENDING)));
        when(suggestionMapper.update(any(), any())).thenReturn(1);

        service.adopt(STORE_ID, OPERATOR_ID, Map.of(100L, SUGGESTION_ID), REQUEST_ID);

        AbstractWrapper<?, ?, ?> wrapper = captureUpdate();
        String sqlSet = wrapper.getSqlSet();
        assertTrue(sqlSet.contains("status="), sqlSet);
        assertTrue(sqlSet.contains("request_id="), sqlSet);
        verify(aiAdoptionSupport).adopt(AiTaskType.REPLENISHMENT, AiBizType.STORE_REPLENISHMENT,
                STORE_ID, LOG_ID, OPERATOR_ID);
    }

    @Test
    void alreadyAdoptedSuggestionMustNotBeOverwrittenBySecondSubmission() {
        when(suggestionMapper.selectList(any())).thenReturn(List.of(row(SUGGESTION_ID, STORE_ID,
                ReplenishmentSuggestion.STATUS_ADOPTED)));

        service.adopt(STORE_ID, OPERATOR_ID, Map.of(100L, SUGGESTION_ID), REQUEST_ID);

        verify(suggestionMapper, never()).update(any(), any());
        verifyNoInteractions(aiAdoptionSupport);
    }

    /**
     * 商品换了但沿用旧建议 ID 属于借用别人的建议：采纳记录会挂到错误商品上，
     * 必须和越权引用一样拦在更新之前
     */
    @Test
    void suggestionOfAnotherProductMustBeRejected() {
        when(suggestionMapper.selectList(any())).thenReturn(List.of(row(SUGGESTION_ID, STORE_ID,
                ReplenishmentSuggestion.STATUS_PENDING)));

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.adopt(STORE_ID, OPERATOR_ID, Map.of(200L, SUGGESTION_ID), REQUEST_ID));
        assertEquals("INVALID_SUGGESTION", error.getErrorCode());
        verify(suggestionMapper, never()).update(any(), any());
        verifyNoInteractions(aiAdoptionSupport);
    }

    @Test
    void invalidateMustClearRequestIdAndRevertBatchLogWhenNothingLeft() {
        when(suggestionMapper.selectList(any())).thenReturn(List.of(row(SUGGESTION_ID, STORE_ID,
                ReplenishmentSuggestion.STATUS_ADOPTED)));
        when(suggestionMapper.update(any(), any())).thenReturn(1);
        when(suggestionMapper.selectCount(any())).thenReturn(0L);

        service.invalidateByRequest(STORE_ID, REQUEST_ID, "要货单已撤回");

        AbstractWrapper<?, ?, ?> wrapper = captureUpdate();
        String sqlSet = wrapper.getSqlSet();
        assertTrue(sqlSet.contains("status="), sqlSet);
        assertTrue(sqlSet.contains("request_id="), sqlSet);
        // 清空 request_id 必须真的把 null 放进参数，否则列保持旧单号
        assertTrue(wrapper.getParamNameValuePairs().containsValue(null));
        verify(aiAdoptionSupport).invalidateBatch(AiTaskType.REPLENISHMENT, AiBizType.STORE_REPLENISHMENT,
                STORE_ID, LOG_ID, "要货单已撤回");
    }

    @Test
    void invalidateMustKeepBatchLogWhenAnotherRowOfTheBatchIsStillAdopted() {
        when(suggestionMapper.selectList(any())).thenReturn(List.of(row(SUGGESTION_ID, STORE_ID,
                ReplenishmentSuggestion.STATUS_ADOPTED)));
        when(suggestionMapper.update(any(), any())).thenReturn(1);
        when(suggestionMapper.selectCount(any())).thenReturn(1L);

        service.invalidateByRequest(STORE_ID, REQUEST_ID, "要货单已驳回");

        verify(aiAdoptionSupport, never()).invalidateBatch(any(), any(), anyLong(), anyLong(), any());
    }

    @Test
    void requestWithoutAdoptedSuggestionMustNotTouchAnything() {
        when(suggestionMapper.selectList(any())).thenReturn(List.of());

        service.invalidateByRequest(STORE_ID, REQUEST_ID, "要货单已撤回");

        verify(suggestionMapper, never()).update(any(), any());
        verifyNoInteractions(aiAdoptionSupport);
    }

    @Test
    void listMustUseFixedTemplateAndExposeNoReasonField() throws NoSuchFieldException {
        ReplenishmentSuggestion pending = row(SUGGESTION_ID, STORE_ID, ReplenishmentSuggestion.STATUS_PENDING);
        pending.setAsOfDate(LocalDate.of(2026, 12, 7));
        pending.setSuggestedQty(new BigDecimal("12.00"));
        ReplenishmentSuggestion rowWithLatestDate = row(SUGGESTION_ID, STORE_ID,
                ReplenishmentSuggestion.STATUS_PENDING);
        rowWithLatestDate.setAsOfDate(LocalDate.of(2026, 12, 7));
        when(suggestionMapper.selectOne(any())).thenReturn(rowWithLatestDate);
        when(suggestionMapper.selectList(any())).thenReturn(List.of(pending));
        Product product = new Product();
        product.setId(100L);
        product.setProductName("矿泉水");
        product.setUnit("1");
        when(productMapper.selectBatchIds(any())).thenReturn(List.of(product));

        List<ReplenishmentSuggestionStoreDTO> list = service.listForStore(STORE_ID);

        assertEquals(1, list.size());
        // 句子只到数量为止：落库的 unit 是 product_unit 的字典码，拼进去门店就读成「建议补货 121」
        assertEquals("建议补货 12", list.get(0).getText());
        assertEquals("1", list.get(0).getUnit());
        assertEquals(ReplenishmentSuggestion.STATUS_PENDING, list.get(0).getStatus().intValue());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Wrapper<ReplenishmentSuggestion>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(suggestionMapper).selectList(captor.capture());
        // 建议量为 0 的行没有要补的货，列出来只会让门店逐行确认「这条不用管」
        assertTrue(captor.getValue().getSqlSegment().contains("suggested_qty >"),
                captor.getValue().getSqlSegment());
        assertThrows(NoSuchFieldException.class,
                () -> ReplenishmentSuggestionStoreDTO.class.getDeclaredField("reason"));
    }

    @Test
    void ignoredRowMustExplainCooldownEndInsteadOfBareStatus() {
        ReplenishmentSuggestion ignored = row(SUGGESTION_ID, STORE_ID, ReplenishmentSuggestion.STATUS_IGNORED);
        ignored.setAsOfDate(LocalDate.of(2026, 12, 7));
        ignored.setIgnoredUntil(LocalDate.of(2026, 12, 14));
        when(suggestionMapper.selectOne(any())).thenReturn(ignored);
        when(suggestionMapper.selectList(any())).thenReturn(List.of(ignored));
        when(productMapper.selectBatchIds(any())).thenReturn(List.of());

        List<ReplenishmentSuggestionStoreDTO> list = service.listForStore(STORE_ID);

        assertEquals("已忽略，至 2026-12-14 前不再提示", list.get(0).getText());
    }

    private ReplenishmentSuggestion row(long id, long storeId, int status) {
        ReplenishmentSuggestion row = new ReplenishmentSuggestion();
        row.setId(id);
        row.setStoreId(storeId);
        row.setProductId(100L);
        row.setStatus(status);
        row.setAiTaskId(LOG_ID);
        row.setRequestId(status == ReplenishmentSuggestion.STATUS_ADOPTED ? REQUEST_ID : null);
        return row;
    }

    private AbstractWrapper<?, ?, ?> captureUpdate() {
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Wrapper<ReplenishmentSuggestion>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(suggestionMapper).update(any(), captor.capture());
        return (AbstractWrapper<?, ?, ?>) captor.getValue();
    }
}
