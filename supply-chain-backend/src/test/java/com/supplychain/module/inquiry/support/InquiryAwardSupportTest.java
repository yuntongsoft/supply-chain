package com.supplychain.module.inquiry.support;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.supplychain.common.ai.AiAdoptionSupport;
import com.supplychain.common.ai.AiBizType;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.inquiry.entity.InquiryOrder;
import com.supplychain.module.inquiry.entity.Quote;
import com.supplychain.module.inquiry.entity.QuoteItem;
import com.supplychain.module.inquiry.mapper.InquiryOrderMapper;
import com.supplychain.module.inquiry.mapper.QuoteItemMapper;
import com.supplychain.module.inquiry.mapper.QuoteMapper;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.supplier.service.SupplierManagementService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 定标与取消中标的 AI 回写接线：bizId 用错对象、异常出口漏退，都会让采纳分子与业务既成事实
 * 长期对不上，而支撑层的用例只知道自己收到了什么，管不到调用方传了什么。
 *
 * @author supply-chain
 * @since 2026-12-05
 */
@ExtendWith(MockitoExtension.class)
class InquiryAwardSupportTest {

    private static final long QUOTE_ID = 3L;
    private static final long INQUIRY_ID = 12L;
    private static final long PRODUCT_ID = 20L;
    private static final long SUPPLIER_ID = 7L;
    private static final long AI_TASK_ID = 91L;
    private static final long OPERATOR_ID = 8L;

    @Mock
    private QuoteMapper quoteMapper;
    @Mock
    private QuoteItemMapper quoteItemMapper;
    @Mock
    private InquiryOrderMapper inquiryOrderMapper;
    @Mock
    private PurchaseOrderMapper purchaseOrderMapper;
    @Mock
    private SupplierManagementService supplierManagementService;
    @Mock
    private AiAdoptionSupport aiAdoptionSupport;

    @InjectMocks
    private InquiryAwardSupport support;

    @BeforeAll
    static void installColumnCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        for (Class<?> entity : List.of(Quote.class, QuoteItem.class, InquiryOrder.class, PurchaseOrder.class)) {
            LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, entity));
        }
    }

    @Test
    void awardMustAdoptAgainstTheInquiryNotTheQuote() {
        givenAwardable(0L);
        when(quoteItemMapper.update(isNull(), any())).thenReturn(1);
        when(quoteMapper.selectList(any())).thenReturn(List.of());
        when(quoteItemMapper.selectList(any())).thenReturn(List.of(wonItem()));

        withLogin(() -> support.selectQuote(QUOTE_ID, PRODUCT_ID, 100, AI_TASK_ID));

        verify(aiAdoptionSupport).adopt(AiTaskType.BID_EVALUATION, AiBizType.INQUIRY_ORDER,
                INQUIRY_ID, AI_TASK_ID, OPERATOR_ID);
    }

    /**
     * 明细没命中就抛错，此时一个字的 AI 状态都不该动：
     * 报价行还是待评标，把草稿标成已采纳等于凭空造一次采纳
     */
    @Test
    void awardMustNotAdoptWhenTheQuoteItemWasNotUpdated() {
        givenAwardable(0L);
        when(quoteItemMapper.update(isNull(), any())).thenReturn(0);

        assertThrows(BusinessException.class,
                () -> withLogin(() -> support.selectQuote(QUOTE_ID, PRODUCT_ID, 100, AI_TASK_ID)));

        verifyNoInteractions(aiAdoptionSupport);
    }

    /**
     * 取消中标只退评标环节：supplierId 传 null、task 传 BID_EVALUATION，
     * 少限定一项就会把这家供应商自己的报价识别草稿一起退回
     */
    @Test
    void cancelMustRevertOnlyBidEvaluationRowsOfThisInquiry() {
        givenAwardable(0L);
        when(quoteItemMapper.update(isNull(), any())).thenReturn(1);
        when(quoteItemMapper.selectList(any())).thenReturn(List.of(wonItem()));

        support.cancelQuoteSelection(QUOTE_ID, PRODUCT_ID);

        verify(aiAdoptionSupport).invalidate(AiTaskType.BID_EVALUATION, AiBizType.INQUIRY_ORDER,
                INQUIRY_ID, null, "取消中标，评标建议退回待处置");
    }

    /**
     * 「已生成采购单」时取消被拒，回退必须留在外层：
     * 内层任何一条抛错出口都不该把已经落地的采纳抹掉
     */
    @Test
    void cancelMustNotRevertWhenTheAwardCannotBeCancelled() {
        givenAwardable(1L);

        assertThrows(BusinessException.class, () -> support.cancelQuoteSelection(QUOTE_ID, PRODUCT_ID));

        verifyNoInteractions(aiAdoptionSupport);
    }

    private QuoteItem wonItem() {
        QuoteItem item = new QuoteItem();
        item.setQuoteId(QUOTE_ID);
        item.setProductId(PRODUCT_ID);
        item.setStatus(StatusEnum.QuoteStatus.WON.getValue());
        return item;
    }

    private void givenAwardable(long purchaseOrderCount) {
        Quote quote = new Quote();
        quote.setId(QUOTE_ID);
        quote.setInquiryId(INQUIRY_ID);
        quote.setSupplierId(SUPPLIER_ID);
        quote.setStatus(StatusEnum.QuoteStatus.QUOTED.getValue());
        when(quoteMapper.selectById(QUOTE_ID)).thenReturn(quote);

        InquiryOrder inquiry = new InquiryOrder();
        inquiry.setId(INQUIRY_ID);
        inquiry.setStatus(StatusEnum.InquiryStatus.EVALUATING.getValue());
        when(inquiryOrderMapper.selectOne(any())).thenReturn(inquiry);
        when(purchaseOrderMapper.selectCount(any())).thenReturn(purchaseOrderCount);
    }

    private void withLogin(Runnable action) {
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            stpUtil.when(StpUtil::isLogin).thenReturn(true);
            stpUtil.when(StpUtil::getLoginIdAsLong).thenReturn(OPERATOR_ID);
            action.run();
        }
    }
}
