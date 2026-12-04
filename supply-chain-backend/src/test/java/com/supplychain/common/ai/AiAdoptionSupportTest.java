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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 采纳回写的边界：不带 aiTaskId 必须一分零改动，跨单据的 ID 只能忽略不能报错，
 * 撤回后的失效回退要把已采纳行退回，否则采纳率分子里永远留着一次已经撤销的定标。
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
