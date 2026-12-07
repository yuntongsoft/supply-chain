package com.supplychain.common.ai;

import com.supplychain.common.config.AsyncConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * 投递时序：事务内绝不能调用模型（AI 超时会回滚整笔审核），队列满也不能把已提交的业务带崩。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@ExtendWith(MockitoExtension.class)
class AiTaskDispatcherTest {

    @Mock
    private ThreadPoolTaskExecutor executor;

    @AfterEach
    void releaseTransaction() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void submitMustHandJobToPoolAndReportSuccess() {
        Runnable job = () -> {
        };

        assertTrue(new AiTaskDispatcher(executor).submit(job));

        verify(executor).execute(job);
    }

    @Test
    void fullQueueMustReturnBusyInsteadOfThrowing() {
        stubRejection();

        assertFalse(new AiTaskDispatcher(executor).submit(() -> {
        }));
    }

    @Test
    void dispatchInsideTransactionMustWaitForCommit() {
        TransactionSynchronizationManager.initSynchronization();
        Runnable job = () -> {
        };

        new AiTaskDispatcher(executor).dispatchAfterCommit(job);

        verify(executor, never()).execute(any());
        triggerAfterCommit();
        verify(executor).execute(job);
    }

    @Test
    void dispatchWithoutTransactionMustSubmitAtOnce() {
        Runnable job = () -> {
        };

        new AiTaskDispatcher(executor).dispatchAfterCommit(job);

        verify(executor).execute(job);
    }

    @Test
    void queueFullAfterCommitMustOnlyLog() {
        TransactionSynchronizationManager.initSynchronization();
        stubRejection();
        new AiTaskDispatcher(executor).dispatchAfterCommit(() -> {
        });

        assertDoesNotThrow(this::triggerAfterCommit);
    }

    /**
     * 采纳回写用的是原地收尾而不是线程池：队列满时的拒绝会把真实采纳从分子里丢掉。
     * 但回滚中的事务不能看到回写，所以有事务时仍然只挂 afterCommit。
     */
    @Test
    void runAfterCommitInsideTransactionMustWaitForCommit() {
        TransactionSynchronizationManager.initSynchronization();
        AtomicReference<Boolean> done = new AtomicReference<>(false);

        new AiTaskDispatcher(executor).runAfterCommit(() -> done.set(true));

        assertFalse(done.get());
        triggerAfterCommit();
        assertTrue(done.get());
    }

    @Test
    void runAfterCommitWithoutTransactionMustExecuteInline() {
        AtomicReference<Boolean> done = new AtomicReference<>(false);

        new AiTaskDispatcher(executor).runAfterCommit(() -> done.set(true));

        assertTrue(done.get());
    }

    @Test
    void failingAfterCommitActionMustNotTurnCommittedRequestIntoError() {
        TransactionSynchronizationManager.initSynchronization();
        Runnable boom = () -> {
            throw new IllegalStateException("Table doesn't exist");
        };

        new AiTaskDispatcher(executor).runAfterCommit(boom);

        assertDoesNotThrow(this::triggerAfterCommit);
    }

    /**
     * 池参数与投递路径一起钉住：任务要经 AiTaskDispatcher 落到 ai-task- 线程上，
     * 线程名同时是排障日志与成因串里区分两套池的唯一线索（操作日志池前缀 async-task-，CallerRuns）。
     */
    @Test
    void aiPoolMustBeIndependentAndBounded() throws InterruptedException {
        ThreadPoolTaskExecutor pool = new AsyncConfig().aiTaskExecutor();
        AtomicReference<String> threadName = new AtomicReference<>();
        CountDownLatch done = new CountDownLatch(1);
        try {
            assertEquals(2, pool.getCorePoolSize());
            assertEquals(4, pool.getMaxPoolSize());
            assertEquals(20, pool.getQueueCapacity());

            assertTrue(new AiTaskDispatcher(pool).submit(() -> {
                threadName.set(Thread.currentThread().getName());
                done.countDown();
            }));
            assertTrue(done.await(5, TimeUnit.SECONDS), "任务要跑到池的工作线程上，不能在调用线程执行");
            assertTrue(threadName.get().startsWith("ai-task-"), "实际线程：" + threadName.get());
            assertNotEquals(Thread.currentThread().getName(), threadName.get());
        } finally {
            pool.shutdown();
        }
    }

    /**
     * 队列满即拒是 status=0 兜底重投的前提：改成 CallerRuns 的话，
     * 一次 30 秒的模型调用会占住调用线程，串联投递又把业务事务拖回来。
     */
    @Test
    void aiPoolMustRejectOnceSaturated() throws InterruptedException {
        ThreadPoolTaskExecutor pool = new AsyncConfig().aiTaskExecutor();
        AiTaskDispatcher dispatcher = new AiTaskDispatcher(pool);
        CountDownLatch release = new CountDownLatch(1);
        try {
            for (int i = 1; i <= 24; i++) {
                assertTrue(dispatcher.submit(blocking(release)), "在途第 " + i + " 个任务应能入池");
            }
            assertFalse(dispatcher.submit(blocking(release)));
        } finally {
            release.countDown();
            pool.shutdown();
        }
    }

    private Runnable blocking(CountDownLatch release) {
        return () -> {
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        };
    }

    private void stubRejection() {
        doThrow(new RejectedExecutionException("Queue full")).when(executor).execute(any());
    }

    private void triggerAfterCommit() {
        for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
            sync.afterCommit();
        }
    }
}
