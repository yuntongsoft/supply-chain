package com.supplychain.common.ai;

import com.supplychain.module.system.entity.AiTaskLog;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 采纳回写的边界：不带 aiTaskId 必须一分零改动，跨单据的 ID 只能忽略不能报错，
 * 撤回后的失效回退要把已采纳行退回，否则采纳率分子里永远留着一次已经撤销的定标；
 * 「不再提示」走的是同一条校验，但要当场生效而不是等提交。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@ExtendWith(MockitoExtension.class)
class AiAdoptionSupportTest {

    private static final long TASK_ID = 31L;
    private static final long BIZ_ID = 12L;
    private static final long OPERATOR_ID = 8L;

    @Mock
    private AiTaskLedger ledger;
    @Mock
    private ThreadPoolTaskExecutor executor;

    private AiAdoptionSupport support;

    /**
     * 用真实投递器而不是 mock：回写「只在提交后发生」正是这里要测的时序
     */
    @BeforeEach
    void setUp() {
        support = new AiAdoptionSupport(ledger, new AiTaskDispatcher(executor));
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void releaseTransaction() {
        TransactionSynchronizationManager.clearSynchronization();
    }

    @Test
    void submitWithoutDraftMustNotTouchLedger() {
        support.adopt(AiTaskType.BID_EVALUATION, AiBizType.INQUIRY_ORDER, BIZ_ID, null, OPERATOR_ID);

        verifyNoInteractions(ledger);
    }

    @Test
    void matchedDraftMustBeWrittenBackAfterBusinessCommit() {
        when(ledger.find(TASK_ID)).thenReturn(row(AiTaskType.BID_EVALUATION.getCode(),
                AiBizType.INQUIRY_ORDER, BIZ_ID));
        when(ledger.adopt(TASK_ID, OPERATOR_ID)).thenReturn(1);

        support.adopt(AiTaskType.BID_EVALUATION, AiBizType.INQUIRY_ORDER, BIZ_ID, TASK_ID, OPERATOR_ID);

        assertFalse(TransactionSynchronizationManager.getSynchronizations().isEmpty());
        verify(ledger, never()).adopt(anyLong(), anyLong());

        triggerAfterCommit();
        verify(ledger).adopt(TASK_ID, OPERATOR_ID);
    }

    @Test
    void forgedTaskFromAnotherOrderMustBeIgnoredSilently() {
        when(ledger.find(TASK_ID)).thenReturn(row(AiTaskType.BID_EVALUATION.getCode(),
                AiBizType.PURCHASE_ORDER, 99L));

        assertDoesNotThrow(() -> {
            support.adopt(AiTaskType.BID_EVALUATION, AiBizType.INQUIRY_ORDER, BIZ_ID, TASK_ID, OPERATOR_ID);
            triggerAfterCommit();
        });

        verify(ledger, never()).adopt(anyLong(), anyLong());
    }

    @Test
    void taskTypeMismatchMustNotBeCountedAsAdoption() {
        when(ledger.find(TASK_ID)).thenReturn(row(AiTaskType.PURCHASE_ORDER_DRAFT.getCode(),
                AiBizType.INQUIRY_ORDER, BIZ_ID));

        support.adopt(AiTaskType.BID_EVALUATION, AiBizType.INQUIRY_ORDER, BIZ_ID, TASK_ID, OPERATOR_ID);
        triggerAfterCommit();

        verify(ledger, never()).adopt(anyLong(), anyLong());
    }

    @Test
    void missingRowMustBeSkippedInsteadOfReported() {
        support.adopt(AiTaskType.BID_EVALUATION, AiBizType.INQUIRY_ORDER, BIZ_ID, TASK_ID, OPERATOR_ID);
        triggerAfterCommit();

        verify(ledger).find(TASK_ID);
        verify(ledger, never()).adopt(anyLong(), anyLong());
    }

    @Test
    void secondWriteBackMustNotRaiseEvenThoughItHitsZeroRows() {
        when(ledger.find(TASK_ID)).thenReturn(row(AiTaskType.QUOTE_OCR.getCode(),
                AiBizType.INQUIRY_ORDER, BIZ_ID));
        when(ledger.adopt(TASK_ID, OPERATOR_ID)).thenReturn(0);

        assertDoesNotThrow(() -> {
            support.adopt(AiTaskType.QUOTE_OCR, AiBizType.INQUIRY_ORDER, BIZ_ID, TASK_ID, OPERATOR_ID);
            triggerAfterCommit();
        });
        verify(ledger).adopt(TASK_ID, OPERATOR_ID);
    }

    @Test
    void invalidateWholeOrderMustRevertEveryTaskOnIt() {
        when(ledger.invalidateByBiz(AiBizType.INQUIRY_ORDER, BIZ_ID, null, null, "询价单已关闭")).thenReturn(2);

        support.invalidate(AiBizType.INQUIRY_ORDER, BIZ_ID, "询价单已关闭");
        // 失效回退也要等提交：审核事务里退采纳行，回滚后就留下一批状态被改过的草稿
        verify(ledger, never()).invalidateByBiz(anyString(), anyLong(), any(), any(), anyString());

        triggerAfterCommit();

        verify(ledger).invalidateByBiz(AiBizType.INQUIRY_ORDER, BIZ_ID, null, null, "询价单已关闭");
    }

    /**
     * 取消中标只该退评标草稿，供应商撤回报价只该退它自己那一行，
     * 少传一个过滤条件就会把别的环节的采纳一起抹掉
     */
    @Test
    void scopedInvalidateMustPassTaskAndSupplierThrough() {
        when(ledger.invalidateByBiz(AiBizType.INQUIRY_ORDER, BIZ_ID, AiTaskType.QUOTE_OCR.getCode(), 7L,
                "供应商已撤回报价")).thenReturn(1);

        support.invalidate(AiTaskType.QUOTE_OCR, AiBizType.INQUIRY_ORDER, BIZ_ID, 7L, "供应商已撤回报价");
        triggerAfterCommit();

        verify(ledger).invalidateByBiz(AiBizType.INQUIRY_ORDER, BIZ_ID, AiTaskType.QUOTE_OCR.getCode(), 7L,
                "供应商已撤回报价");
    }

    /**
     * 批量草稿按行撤回：只退指向该批日志的那一行，且仍要等提交；
     * 传进来的日志不属于本门店时静默跳过，不让一条脏 ID 改动别的门店的批量行。
     */
    @Test
    void batchInvalidateRevertsOnlyThatLogAfterCommit() {
        when(ledger.find(TASK_ID)).thenReturn(row(AiTaskType.REPLENISHMENT.getCode(),
                AiBizType.STORE_REPLENISHMENT, BIZ_ID));
        when(ledger.revertAdopted(TASK_ID, "要货单已撤回")).thenReturn(1);

        support.invalidateBatch(AiTaskType.REPLENISHMENT, AiBizType.STORE_REPLENISHMENT, BIZ_ID, TASK_ID,
                "要货单已撤回");
        verify(ledger, never()).revertAdopted(anyLong(), anyString());

        triggerAfterCommit();
        verify(ledger).revertAdopted(TASK_ID, "要货单已撤回");
    }

    @Test
    void batchInvalidateOfForeignStoreMustBeIgnored() {
        when(ledger.find(TASK_ID)).thenReturn(row(AiTaskType.REPLENISHMENT.getCode(),
                AiBizType.STORE_REPLENISHMENT, 99L));

        support.invalidateBatch(AiTaskType.REPLENISHMENT, AiBizType.STORE_REPLENISHMENT, BIZ_ID, TASK_ID,
                "要货单已撤回");
        triggerAfterCommit();

        verify(ledger, never()).revertAdopted(anyLong(), anyString());
    }

    /**
     * 撤回报价要退的是这一家供应商的两种识别草稿：图片/PDF 那行与表头映射那行。
     * 只退一个码的话另一条会停在已采纳，成为采纳率分子里的既成事实。
     */
    @Test
    void collectionInvalidateRevertsEachTaskSeparately() {
        support.invalidate(Set.of(AiTaskType.QUOTE_OCR, AiTaskType.QUOTE_SHEET_MAPPING),
                AiBizType.INQUIRY_ORDER, BIZ_ID, 7L, "供应商已撤回报价");
        triggerAfterCommit();

        verify(ledger).invalidateByBiz(AiBizType.INQUIRY_ORDER, BIZ_ID, AiTaskType.QUOTE_OCR.getCode(), 7L,
                "供应商已撤回报价");
        verify(ledger).invalidateByBiz(AiBizType.INQUIRY_ORDER, BIZ_ID, AiTaskType.QUOTE_SHEET_MAPPING.getCode(),
                7L, "供应商已撤回报价");
    }

    /** 提交侧带回来的 ID 属于集合内任一环节都算本次提交用的那份草稿 */
    @Test
    void collectionAdoptAcceptsAnyTaskInTheSet() {
        when(ledger.find(TASK_ID)).thenReturn(row(AiTaskType.QUOTE_SHEET_MAPPING.getCode(),
                AiBizType.INQUIRY_ORDER, BIZ_ID));
        when(ledger.adopt(TASK_ID, OPERATOR_ID)).thenReturn(1);

        support.adopt(Set.of(AiTaskType.QUOTE_OCR, AiTaskType.QUOTE_SHEET_MAPPING),
                AiBizType.INQUIRY_ORDER, BIZ_ID, TASK_ID, OPERATOR_ID);
        triggerAfterCommit();

        verify(ledger).adopt(TASK_ID, OPERATOR_ID);
    }

    /** 放行两个码不等于放开校验：集合外的环节仍然不能被这次提交写成已采纳 */
    @Test
    void collectionAdoptRejectsTaskOutsideTheSet() {
        when(ledger.find(TASK_ID)).thenReturn(row(AiTaskType.BID_EVALUATION.getCode(),
                AiBizType.INQUIRY_ORDER, BIZ_ID));

        support.adopt(Set.of(AiTaskType.QUOTE_OCR, AiTaskType.QUOTE_SHEET_MAPPING),
                AiBizType.INQUIRY_ORDER, BIZ_ID, TASK_ID, OPERATOR_ID);
        triggerAfterCommit();

        verify(ledger, never()).adopt(anyLong(), anyLong());
    }

    /**
     * 撤回报价/关闭询价都是已落库的业务动作：记账表缺失时回退失败只能吞掉，
     * 抛出去会让前端看到「撤回失败」而单据其实已经撤了。
     */
    @Test
    void ledgerFailureMustNotBreakTheBusinessAction() {
        when(ledger.invalidateByBiz(anyString(), anyLong(), any(), any(), anyString()))
                .thenThrow(new IllegalStateException("Table 'ai_task_log' doesn't exist"));
        when(ledger.find(TASK_ID)).thenThrow(new IllegalStateException("Table 'ai_task_log' doesn't exist"));

        assertDoesNotThrow(() -> {
            support.invalidate(AiBizType.PURCHASE_REQUEST, BIZ_ID, "要货单已撤回");
            support.adopt(AiTaskType.BID_EVALUATION, AiBizType.INQUIRY_ORDER, BIZ_ID, TASK_ID, OPERATOR_ID);
            triggerAfterCommit();
        });
    }

    /**
     * 「不再提示」不是业务动作的附属回写，它自己就是终点：必须当场生效，
     * 套上 afterCommit 会让接口在没有事务时静默不执行，前端提示成功而草稿还在。
     */
    @Test
    void ignoreTakesEffectImmediatelyWithoutWaitingForCommit() {
        when(ledger.find(TASK_ID)).thenReturn(row(AiTaskType.BID_EVALUATION.getCode(),
                AiBizType.INQUIRY_ORDER, BIZ_ID));
        when(ledger.ignore(TASK_ID, OPERATOR_ID)).thenReturn(1);

        assertTrue(support.ignore(AiTaskType.BID_EVALUATION, AiBizType.INQUIRY_ORDER, BIZ_ID, TASK_ID,
                OPERATOR_ID));
        verify(ledger).ignore(TASK_ID, OPERATOR_ID);
        assertTrue(TransactionSynchronizationManager.getSynchronizations().isEmpty(),
                "忽略回写被推迟到提交后，接口返回时行还没改");
    }

    /**
     * 采纳与忽略共用同一道归属校验：伪造别单或别环节的 aiTaskId 只能返回 false，
     * 否则前端会把「已处置」提示给一条根本不属于自己的草稿。
     */
    @Test
    void ignoreMustRejectForeignBizAndForeignTask() {
        when(ledger.find(TASK_ID)).thenReturn(row(AiTaskType.BID_EVALUATION.getCode(),
                AiBizType.PURCHASE_ORDER, 99L));
        assertFalse(support.ignore(AiTaskType.BID_EVALUATION, AiBizType.INQUIRY_ORDER, BIZ_ID, TASK_ID,
                OPERATOR_ID));

        when(ledger.find(TASK_ID)).thenReturn(row(AiTaskType.QUOTE_OCR.getCode(),
                AiBizType.INQUIRY_ORDER, BIZ_ID));
        assertFalse(support.ignore(AiTaskType.BID_EVALUATION, AiBizType.INQUIRY_ORDER, BIZ_ID, TASK_ID,
                OPERATOR_ID));

        verify(ledger, never()).ignore(anyLong(), anyLong());
    }

    /**
     * 条件更新 1→3 打空行时返回 false 而不是抛错：这条建议多半已经被采纳或被别人忽略，
     * 前端要的是「这条已经不在了」，不是 500。
     */
    @Test
    void ignoreOfAlreadyHandledDraftReportsNothingChanged() {
        when(ledger.find(TASK_ID)).thenReturn(row(AiTaskType.BID_EVALUATION.getCode(),
                AiBizType.INQUIRY_ORDER, BIZ_ID));
        when(ledger.ignore(TASK_ID, OPERATOR_ID)).thenReturn(0);

        assertFalse(support.ignore(AiTaskType.BID_EVALUATION, AiBizType.INQUIRY_ORDER, BIZ_ID, TASK_ID,
                OPERATOR_ID));
    }

    @Test
    void ignoreOfMissingRowIsFalseNotAnError() {
        assertFalse(support.ignore(AiTaskType.BID_EVALUATION, AiBizType.INQUIRY_ORDER, BIZ_ID, TASK_ID,
                OPERATOR_ID));

        verify(ledger).find(TASK_ID);
        verify(ledger, never()).ignore(anyLong(), anyLong());
    }

    private AiTaskLog row(String taskType, String bizType, Long bizId) {
        AiTaskLog row = new AiTaskLog();
        row.setId(TASK_ID);
        row.setTaskType(taskType);
        row.setBizType(bizType);
        row.setBizId(bizId);
        row.setStatus(AiTaskLedger.STATUS_GENERATED);
        return row;
    }

    private void triggerAfterCommit() {
        for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
            sync.afterCommit();
        }
    }
}
