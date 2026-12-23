package com.supplychain.module.store.service.impl;

import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.ai.AiAdoptionSupport;
import com.supplychain.common.ai.AiBizType;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.purchase.entity.PurchaseRequest;
import com.supplychain.module.purchase.mapper.PurchaseRequestMapper;
import com.supplychain.module.purchase.service.ReplenishmentSuggestionService;
import com.supplychain.module.store.entity.StoreAccount;
import com.supplychain.module.store.mapper.StoreMapper;
import com.supplychain.module.store.vo.StorePurchaseRequestCreateVO;
import com.supplychain.module.system.service.SysNotificationService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 门店撤回要货单与 AI 采纳状态的配对：撤回是有条件更新，抢输的那一刻
 * 单据还停在待审核，此时把建议行退回待处置会让采纳率凭一次失败点击掉一格。
 * 驳回已读同理靠条件更新清零首页待办，落点写歪一次就再也回不来。
 *
 * @author LiuShengDong
 * @since 2026-12-05
 */
@ExtendWith(MockitoExtension.class)
class StorePurchaseRequestServiceImplTest {

    private static final long REQUEST_ID = 4L;
    private static final long STORE_ID = 5L;

    @Mock
    private PurchaseRequestMapper purchaseRequestMapper;
    @Mock
    private StoreMapper storeMapper;
    @Mock
    private SysNotificationService sysNotificationService;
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

        runAsStore(() -> service.withdraw(REQUEST_ID));

        verify(aiAdoptionSupport).invalidate(AiBizType.PURCHASE_REQUEST, REQUEST_ID, "要货单已撤回");
        verify(replenishmentSuggestionService).invalidateByRequest(STORE_ID, REQUEST_ID, "要货单已撤回");
    }

    /** 总部刚好审核通过时条件更新影响 0 行，撤回没生效就不该动采纳状态 */
    @Test
    void withdrawMustNotRevertWhenTheUpdateLostTheRace() {
        givenPendingRequest();
        when(purchaseRequestMapper.update(any(), any())).thenReturn(0);

        assertThrows(BusinessException.class, () -> runAsStore(() -> service.withdraw(REQUEST_ID)));

        verifyNoInteractions(aiAdoptionSupport);
    }

    /**
     * 首页待办的驳回提醒要能自己清零：落点必须钉在「本单已驳回且还没读过」上，
     * 少一个 isNull 条件就会覆盖掉首次查看时间，少一个 status 条件就会给通过单打标记
     */
    @Test
    void ackRejectedOnlyStampsUnreadRejectedRow() {
        givenRejectedRequest();
        runAsStore(() -> service.ackRejected(REQUEST_ID));

        ArgumentCaptor<LambdaUpdateWrapper<PurchaseRequest>> captor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(purchaseRequestMapper).update(any(), captor.capture());
        String where = captor.getValue().getSqlSegment();
        assertTrue(where.contains("status ="), where);
        assertTrue(where.contains("reject_ack_time IS NULL"), where);
        assertTrue(captor.getValue().getSqlSet().contains("reject_ack_time"), captor.getValue().getSqlSet());
    }

    /** 门店看的是自己那张单：别的门店的驳回单不能被这条接口打已读 */
    @Test
    void ackRejectedMustRefuseOtherStoreRequest() {
        PurchaseRequest request = givenRejectedRequest();
        request.setStoreId(STORE_ID + 1);

        assertThrows(BusinessException.class, () -> runAsStore(() -> service.ackRejected(REQUEST_ID)));

        verify(purchaseRequestMapper, never()).update(any(), any());
    }

    /** 待审核单没有「驳回原因」可看，误调也不能留下已读标记，否则首页待办会被悄悄吞掉 */
    @Test
    void ackRejectedMustIgnoreNonRejectedRequest() {
        givenPendingRequest();

        runAsStore(() -> service.ackRejected(REQUEST_ID));

        verify(purchaseRequestMapper, never()).update(any(), any());
    }

    /** 首页待办口径要叠在未读条件上，否则驳回单永远清不掉 */
    @Test
    void listKeepsRejectedOutOfViewOnlyWhenUnreadAsked() {
        givenEmptyPage();

        runAsStore(() -> service.getList(new PageParam(), null, null, null, null, 1));

        String sql = capturedListSql();
        assertTrue(sql.contains("status ="), sql);
        assertTrue(sql.contains("reject_ack_time IS NULL"), sql);
    }

    /** 列表页仍要能回看历史驳回单，所以未读条件是按需叠加，不是默认行为 */
    @Test
    void listKeepsFullScopeWithoutUnreadFlag() {
        givenEmptyPage();

        runAsStore(() -> service.getList(new PageParam(), null, null, null, null, null));

        assertTrue(!capturedListSql().contains("reject_ack_time"), capturedListSql());
    }

    /** 列表的区间筛选与报表「要货单量」同一归期，否则统计里有数、点进列表却筛不出来 */
    @Test
    void listRangeFilterUsesSubmitTime() {
        givenEmptyPage();

        runAsStore(() -> service.getList(new PageParam(), null, null,
                "2026-12-01T00:00:00", "2026-12-10T23:59:59", null));

        assertTrue(capturedListSql().contains("COALESCE(submit_time, create_time)"), capturedListSql());
    }

    /** 提交即要货事件：时刻由服务端在落库那一刻写下，报表归期靠它而不是建档日 */
    @Test
    void createStampsSubmitTimeWhenSubmitted() {
        runAsStore(() -> service.create(new StorePurchaseRequestCreateVO()));

        ArgumentCaptor<PurchaseRequest> captor = ArgumentCaptor.forClass(PurchaseRequest.class);
        verify(purchaseRequestMapper).insert(captor.capture());
        assertNotNull(captor.getValue().getSubmitTime());
        assertEquals(StatusEnum.AuditStatus.PENDING_AUDIT.getValue(), captor.getValue().getStatus());
    }

    private void givenEmptyPage() {
        when(purchaseRequestMapper.selectPage(any(), any())).thenReturn(new Page<PurchaseRequest>());
    }

    private String capturedListSql() {
        ArgumentCaptor<LambdaQueryWrapper<PurchaseRequest>> captor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(purchaseRequestMapper).selectPage(any(), captor.capture());
        return captor.getValue().getSqlSegment();
    }

    private PurchaseRequest givenPendingRequest() {
        return givenRequest(StatusEnum.AuditStatus.PENDING_AUDIT.getValue());
    }

    private PurchaseRequest givenRejectedRequest() {
        return givenRequest(StatusEnum.AuditStatus.REJECTED.getValue());
    }

    private PurchaseRequest givenRequest(String status) {
        PurchaseRequest request = new PurchaseRequest();
        request.setId(REQUEST_ID);
        request.setStoreId(STORE_ID);
        request.setStatus(status);
        when(purchaseRequestMapper.selectById(REQUEST_ID)).thenReturn(request);
        return request;
    }

    private void runAsStore(Runnable action) {
        SaSession session = mock(SaSession.class);
        StoreAccount account = new StoreAccount();
        account.setStoreId(STORE_ID);
        when(session.get("account")).thenReturn(account);
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            stpUtil.when(StpUtil::getTokenSession).thenReturn(session);
            action.run();
        }
    }
}
