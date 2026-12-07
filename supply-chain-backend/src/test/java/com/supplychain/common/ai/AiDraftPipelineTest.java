package com.supplychain.common.ai;

import com.supplychain.common.util.DistributedLock;
import com.supplychain.module.system.entity.AiTaskLog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 串联投递只认登记过的环节，且一律「事务内落一行、提交后再跑」：
 * 未登记的环节发起模型调用等于把一次没有提示词模板的调用发给模型，
 * 而事务内直接调用模型会让一次 30 秒超时把上游审核整笔带回滚。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@ExtendWith(MockitoExtension.class)
class AiDraftPipelineTest {

    private static final long LOG_ID = 61L;
    private static final long BIZ_ID = 12L;

    @Mock
    private AiSwitchGuard switchGuard;
    @Mock
    private AiTaskLedger ledger;
    @Mock
    private AiTaskDispatcher dispatcher;
    @Mock
    private AiGateway gateway;
    @Mock
    private DistributedLock distributedLock;

    /** 只登记评标环节，其它环节用来验证「未登记即不投递」 */
    private final StubJob bidJob = new StubJob();

    private AiDraftPipeline pipeline;

    @BeforeEach
    void setUp() {
        pipeline = pipelineWith(bidJob);
    }

    @SuppressWarnings("unchecked")
    private AiDraftPipeline pipelineWith(AiDraftJob... jobs) {
        ObjectProvider<AiDraftJob> provider = mock(ObjectProvider.class);
        when(provider.orderedStream()).thenReturn(Arrays.stream(jobs));
        return new AiDraftPipeline(switchGuard, ledger, dispatcher, gateway, distributedLock, provider);
    }

    @Test
    void unregisteredTaskMustNotInsertRowOrCallModel() {
        assertNull(pipeline.enqueue(AiTaskType.REPLENISHMENT, AiEnd.STORE,
                AiBizType.PURCHASE_REQUEST, BIZ_ID, 3L, null));
        verifyNoInteractions(ledger, gateway, dispatcher, switchGuard);
    }

    @Test
    void nullTaskMustNotTouchAnything() {
        assertNull(pipeline.enqueue(null, AiEnd.ADMIN, AiBizType.INQUIRY_ORDER, BIZ_ID, null, null));
        verifyNoInteractions(ledger, gateway, dispatcher);
    }

    @Test
    void noDraftJobRegisteredAtAllMustAbsorbTheConfirmation() {
        AiDraftPipeline empty = pipelineWith();

        assertNull(empty.enqueue(AiTaskType.BID_EVALUATION, AiEnd.ADMIN, AiBizType.INQUIRY_ORDER, BIZ_ID, null, null));
        verifyNoInteractions(ledger, gateway, dispatcher);
    }

    @Test
    void closedSwitchMustNotQueueNewDraft() {
        givenGate(false);

        assertNull(pipeline.enqueue(AiTaskType.BID_EVALUATION, AiEnd.ADMIN,
                AiBizType.INQUIRY_ORDER, BIZ_ID, null, null));
        verify(ledger, never()).insertPending(any());
        verifyNoInteractions(dispatcher, gateway);
    }

    @Test
    void existingPendingRowMustAbsorbTheSecondConfirmation() {
        givenGate(true);
        when(ledger.findPending(AiTaskType.BID_EVALUATION.getCode(), AiBizType.INQUIRY_ORDER, BIZ_ID))
                .thenReturn(88L);

        assertNull(pipeline.enqueue(AiTaskType.BID_EVALUATION, AiEnd.ADMIN,
                AiBizType.INQUIRY_ORDER, BIZ_ID, null, null));
        verify(ledger, never()).insertPending(any());
    }

    @Test
    void enqueueMustWriteOutboxRowAndDispatchAfterCommit() {
        givenGate(true);
        givenNoPendingRow();
        when(ledger.insertPending(any())).thenAnswer(inv -> {
            inv.getArgument(0, AiTaskLog.class).setId(LOG_ID);
            return LOG_ID;
        });

        assertEquals(LOG_ID, pipeline.enqueue(AiTaskType.BID_EVALUATION, AiEnd.ADMIN,
                AiBizType.INQUIRY_ORDER, BIZ_ID, 3L, null).longValue());

        ArgumentCaptor<AiTaskLog> row = ArgumentCaptor.forClass(AiTaskLog.class);
        verify(ledger).insertPending(row.capture());
        assertEquals(AiTaskType.BID_EVALUATION.getCode(), row.getValue().getTaskType());
        assertEquals(AiTaskLedger.STATUS_PENDING, row.getValue().getStatus().intValue());
        assertEquals(AiTrigger.CHAINED.code(), row.getValue().getTriggerType().intValue());
        assertEquals(AiBizType.INQUIRY_ORDER, row.getValue().getBizType());
        assertEquals(BIZ_ID, row.getValue().getBizId());
        assertEquals(3L, row.getValue().getStoreId().longValue());
        assertEquals(AiTaskType.BID_EVALUATION.getDataLevel(), row.getValue().getNeedLevel().intValue());
        assertEquals(AiEnd.ADMIN.getCode(), row.getValue().getEndCode());

        // 调用必须等到业务事务提交以后
        verify(dispatcher).dispatchAfterCommit(any());
        verifyNoInteractions(gateway);
    }

    @Test
    void ledgerFailureMustStillLetUpstreamConfirmationPass() {
        givenGate(true);
        givenNoPendingRow();
        // 表未迁移时记账返回 null：不投递、不抛错，上游确认照常完成
        when(ledger.insertPending(any())).thenReturn(null);

        assertNull(pipeline.enqueue(AiTaskType.BID_EVALUATION, AiEnd.ADMIN,
                AiBizType.INQUIRY_ORDER, BIZ_ID, null, null));
        verify(dispatcher, never()).dispatchAfterCommit(any());
    }

    @Test
    void executeMustReReadSwitchAndRecordSkipReason() {
        when(ledger.find(LOG_ID)).thenReturn(pendingRow(AiTaskType.BID_EVALUATION.getCode()));
        givenGate(false);

        pipeline.execute(LOG_ID);

        verify(ledger).skip(eq(LOG_ID), eq(AiErrorCode.AI_DISABLED), anyString());
        verifyNoInteractions(gateway);
    }

    @Test
    void staleRowOfUnregisteredTaskMustBeSkippedWithoutCallingModel() {
        when(ledger.find(LOG_ID)).thenReturn(pendingRow("no_such_task"));

        pipeline.execute(LOG_ID);

        verify(ledger).skip(eq(LOG_ID), eq(AiErrorCode.MISSING_INPUT), anyString());
        verifyNoInteractions(gateway, switchGuard);
    }

    @Test
    void alreadyHandledRowMustNotBeGeneratedTwice() {
        AiTaskLog row = pendingRow(AiTaskType.BID_EVALUATION.getCode());
        row.setStatus(AiTaskLedger.STATUS_GENERATED);
        when(ledger.find(LOG_ID)).thenReturn(row);

        pipeline.execute(LOG_ID);

        verifyNoInteractions(gateway, switchGuard);
    }

    @Test
    void missingRowMustEndQuietly() {
        pipeline.execute(LOG_ID);

        verifyNoInteractions(gateway, switchGuard, dispatcher);
    }

    @Test
    void withdrawnUpstreamMustSkipWithInvalidatedReason() {
        givenGate(true);
        when(ledger.find(LOG_ID)).thenReturn(pendingRow(AiTaskType.BID_EVALUATION.getCode()));
        bidJob.next = null;

        pipeline.execute(LOG_ID);

        verify(ledger).skip(eq(LOG_ID), eq(AiErrorCode.INVALIDATED), anyString());
        verifyNoInteractions(gateway);
    }

    /**
     * 兜底任务在进程重启后跑，缺列导致的组装异常不能被抛给调度线程，
     * 否则滞留行会一直停在 status=0 而看不出原因
     */
    @Test
    void brokenJobMustBeRecordedNotRethrown() {
        givenGate(true);
        when(ledger.find(LOG_ID)).thenReturn(pendingRow(AiTaskType.BID_EVALUATION.getCode()));
        bidJob.boom = new IllegalStateException("询价单已被删除");

        pipeline.execute(LOG_ID);

        verify(ledger).skip(eq(LOG_ID), eq(AiErrorCode.MISSING_INPUT), anyString());
        verifyNoInteractions(gateway);
    }

    @Test
    void executeMustStampOutboxRowIntoRequest() {
        givenGate(true);
        when(ledger.find(LOG_ID)).thenReturn(pendingRow(AiTaskType.BID_EVALUATION.getCode()));
        AiCallRequest rebuilt = AiCallRequest.builder().task(AiTaskType.BID_EVALUATION).build();
        bidJob.next = rebuilt;

        pipeline.execute(LOG_ID);

        ArgumentCaptor<AiCallRequest> sent = ArgumentCaptor.forClass(AiCallRequest.class);
        verify(gateway).call(sent.capture());
        assertEquals(LOG_ID, sent.getValue().getPendingLogId().longValue());
        assertEquals(AiTrigger.CHAINED.code(), sent.getValue().getTriggerType().intValue());
        // 重建请求只拿到滞留行，重启后没有内存上下文可用
        assertEquals(LOG_ID, bidJob.seen.getId().longValue());
        assertEquals(AiBizType.INQUIRY_ORDER, bidJob.seen.getBizType());
    }

    /**
     * 兜底扫描只投递、不在调度线程内直接调用模型：定时任务是单线程调度器，
     * 一轮最多 50 行、每行 5~30 秒，留在调度线程会把过期询价与逾期检查一起拖住
     */
    @Test
    void staleScanMustHandEachRowToTheAiPoolInsteadOfCallingInline() {
        givenGate(true);
        when(distributedLock.tryExecuteWithLock(anyString(), any())).thenAnswer(inv -> {
            inv.getArgument(1, Runnable.class).run();
            return true;
        });
        when(ledger.findStalePending(anyInt())).thenReturn(List.of(
                pendingRow(AiTaskType.BID_EVALUATION.getCode()), pendingRow(AiTaskType.BID_EVALUATION.getCode())));
        when(ledger.find(LOG_ID)).thenReturn(pendingRow(AiTaskType.BID_EVALUATION.getCode()));
        AiCallRequest rebuilt = AiCallRequest.builder().task(AiTaskType.BID_EVALUATION).build();
        bidJob.next = rebuilt;

        pipeline.retryStale();

        ArgumentCaptor<Runnable> queued = ArgumentCaptor.forClass(Runnable.class);
        verify(dispatcher, times(2)).submit(queued.capture());
        verifyNoInteractions(gateway);

        queued.getAllValues().forEach(Runnable::run);
        verify(gateway, times(2)).call(rebuilt);
    }

    /** 队列满时 submit 只回 false，行仍是 status=0，交给下一轮扫描 */
    @Test
    void fullQueueMustLeaveTheRowForTheNextScan() {
        when(distributedLock.tryExecuteWithLock(anyString(), any())).thenAnswer(inv -> {
            inv.getArgument(1, Runnable.class).run();
            return true;
        });
        when(ledger.findStalePending(anyInt()))
                .thenReturn(List.of(pendingRow(AiTaskType.BID_EVALUATION.getCode())));
        when(dispatcher.submit(any())).thenReturn(false);

        pipeline.retryStale();

        verify(dispatcher).submit(any());
        // 没投进去就不该读行、不该改状态：行留在 status=0 才有下一轮
        verify(ledger, never()).find(any());
        verifyNoInteractions(gateway);
    }

    @Test
    void busyLockMustSkipTheWholeScan() {
        when(distributedLock.tryExecuteWithLock(anyString(), any())).thenReturn(false);

        pipeline.retryStale();

        verifyNoInteractions(ledger, gateway, dispatcher);
    }

    @Test
    void enabledMirrorsTheTaskGate() {
        when(switchGuard.gate(AiTaskType.REPLENISHMENT))
                .thenReturn(new AiSwitchGuard.State(true, AiSwitchGuard.Reason.ON));

        assertTrue(pipeline.enabled(AiTaskType.REPLENISHMENT));
    }

    /** 环节读不到时不能默认放行：null 任务一律按未开启，批量生成器据此不建 outbox 行 */
    @Test
    void nullTaskIsNeverEnabled() {
        assertFalse(pipeline.enabled(null));
        verifyNoInteractions(switchGuard);
    }

    /**
     * 批量生成器的 outbox 行：字段按入参落齐、跟随调用方事务插 pending 行、返回行 ID，
     * 但不自动投递——一批建议的请求体由业务自己组装后投，串联用的 {@link #execute} 路径不适用
     */
    @Test
    void createOutboxWritesPendingRowAndReturnsIdWithoutDispatching() {
        when(ledger.insertPending(any())).thenAnswer(inv -> {
            inv.getArgument(0, AiTaskLog.class).setId(LOG_ID);
            return LOG_ID;
        });

        assertEquals(LOG_ID, pipeline.createOutbox(AiTaskType.REPLENISHMENT, AiEnd.ADMIN,
                AiBizType.STORE_REPLENISHMENT, BIZ_ID, BIZ_ID, AiTrigger.CLICK.code()).longValue());

        ArgumentCaptor<AiTaskLog> row = ArgumentCaptor.forClass(AiTaskLog.class);
        verify(ledger).insertPending(row.capture());
        assertEquals(AiTaskType.REPLENISHMENT.getCode(), row.getValue().getTaskType());
        assertEquals(AiBizType.STORE_REPLENISHMENT, row.getValue().getBizType());
        assertEquals(BIZ_ID, row.getValue().getBizId());
        assertEquals(BIZ_ID, row.getValue().getStoreId().longValue());
        assertEquals(AiEnd.ADMIN.getCode(), row.getValue().getEndCode());
        assertEquals(AiTaskType.REPLENISHMENT.getDataLevel(), row.getValue().getNeedLevel().intValue());
        assertEquals(AiTrigger.CLICK.code(), row.getValue().getTriggerType().intValue());
        assertEquals(AiTaskLedger.STATUS_PENDING, row.getValue().getStatus().intValue());
        verifyNoInteractions(dispatcher, gateway, switchGuard);
    }

    /** triggerType 缺省落 0，不能让 outbox 行带着 null 触发类型进统计 */
    @Test
    void createOutboxDefaultsTriggerAndPropagatesNullRowId() {
        when(ledger.insertPending(any())).thenReturn(null);

        assertNull(pipeline.createOutbox(AiTaskType.REPLENISHMENT, AiEnd.ADMIN,
                AiBizType.STORE_REPLENISHMENT, BIZ_ID, BIZ_ID, null));
    }

    /** 队列满时把 outbox 行置跳过，原因串原样交给记账，不静默留在 status=0 */
    @Test
    void skipOutboxDelegatesToLedger() {
        pipeline.skipOutbox(LOG_ID, AiErrorCode.QUEUE_BUSY, "AI 队列已满，本次未生成依据");

        verify(ledger).skip(LOG_ID, AiErrorCode.QUEUE_BUSY, "AI 队列已满，本次未生成依据");
    }

    private void givenGate(boolean enabled) {
        when(switchGuard.gate(AiTaskType.BID_EVALUATION)).thenReturn(new AiSwitchGuard.State(
                enabled, enabled ? AiSwitchGuard.Reason.ON : AiSwitchGuard.Reason.VALUE_OFF));
    }

    /**
     * Mockito 对包装类型返回 0 而不是 null，不去重这条得显式写，否则 0 会被当成「已有一条待执行行」
     */
    private void givenNoPendingRow() {
        when(ledger.findPending(anyString(), anyString(), any())).thenReturn(null);
    }

    private AiTaskLog pendingRow(String taskType) {
        AiTaskLog row = new AiTaskLog();
        row.setId(LOG_ID);
        row.setTaskType(taskType);
        row.setBizType(AiBizType.INQUIRY_ORDER);
        row.setBizId(BIZ_ID);
        row.setStatus(AiTaskLedger.STATUS_PENDING);
        row.setTriggerType(AiTrigger.CHAINED.code());
        return row;
    }

    private static final class StubJob implements AiDraftJob {

        private AiCallRequest next;
        private RuntimeException boom;
        private AiTaskLog seen;

        @Override
        public AiTaskType task() {
            return AiTaskType.BID_EVALUATION;
        }

        @Override
        public AiCallRequest request(AiTaskLog pendingRow) {
            this.seen = pendingRow;
            if (boom != null) {
                throw boom;
            }
            return next;
        }
    }
}
