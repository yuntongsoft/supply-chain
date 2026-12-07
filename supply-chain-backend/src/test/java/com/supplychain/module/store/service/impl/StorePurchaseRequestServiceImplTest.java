package com.supplychain.module.store.service.impl;

import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.supplychain.common.ai.AiAdoptionSupport;
import com.supplychain.common.ai.AiBizType;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.purchase.entity.PurchaseRequest;
import com.supplychain.module.purchase.mapper.PurchaseRequestMapper;
import com.supplychain.module.purchase.service.ReplenishmentSuggestionService;
import com.supplychain.module.store.entity.StoreAccount;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 门店撤回要货单与 AI 采纳状态的配对：撤回是有条件更新，抢输的那一刻
 * 单据还停在待审核，此时把建议行退回待处置会让采纳率凭一次失败点击掉一格。
 *
 * @author supply-chain
 * @since 2026-12-05
 */
@ExtendWith(MockitoExtension.class)
class StorePurchaseRequestServiceImplTest {

    private static final long REQUEST_ID = 4L;
    private static final long STORE_ID = 5L;

    @Mock
    private PurchaseRequestMapper purchaseRequestMapper;
    @Mock
    private AiAdoptionSupport aiAdoptionSupport;
    @Mock
    private ReplenishmentSuggestionService replenishmentSuggestionService;

    @InjectMocks
    private StorePurchaseRequestServiceImpl service;

    @BeforeAll
    static void installColumnCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, PurchaseRequest.class));
    }

    @Test
    void withdrawMustRevertAdoptedSuggestionsOnThisRequest() {
        givenPendingRequest();
        when(purchaseRequestMapper.update(any(), any())).thenReturn(1);

        withdraw();

        verify(aiAdoptionSupport).invalidate(AiBizType.PURCHASE_REQUEST, REQUEST_ID, "要货单已撤回");
        verify(replenishmentSuggestionService).invalidateByRequest(STORE_ID, REQUEST_ID, "要货单已撤回");
    }

    /** 总部刚好审核通过时条件更新影响 0 行，撤回没生效就不该动采纳状态 */
    @Test
    void withdrawMustNotRevertWhenTheUpdateLostTheRace() {
        givenPendingRequest();
        when(purchaseRequestMapper.update(any(), any())).thenReturn(0);

        assertThrows(BusinessException.class, this::withdraw);

        verifyNoInteractions(aiAdoptionSupport);
    }

    private void givenPendingRequest() {
        PurchaseRequest request = new PurchaseRequest();
        request.setId(REQUEST_ID);
        request.setStoreId(STORE_ID);
        request.setStatus(StatusEnum.AuditStatus.PENDING_AUDIT.getValue());
        when(purchaseRequestMapper.selectById(REQUEST_ID)).thenReturn(request);
    }

    private void withdraw() {
        SaSession session = mock(SaSession.class);
        StoreAccount account = new StoreAccount();
        account.setStoreId(STORE_ID);
        when(session.get("account")).thenReturn(account);
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            stpUtil.when(StpUtil::getTokenSession).thenReturn(session);
            service.withdraw(REQUEST_ID);
        }
    }
}
