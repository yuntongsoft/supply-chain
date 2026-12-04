package com.supplychain.common.ai;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.concurrent.RejectedExecutionException;

/**
 * AI 任务投递：一次调用 5~30 秒，绝不能挂在业务事务里，也不能和操作日志线程池抢人。
 * 队列满时只回「没投进去」，由调用侧决定是留 status=0 等兜底，还是直接回 QUEUE_BUSY。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Slf4j
@Component
public class AiTaskDispatcher {

    private final ThreadPoolTaskExecutor executor;

    public AiTaskDispatcher(@Qualifier("aiTaskExecutor") ThreadPoolTaskExecutor executor) {
        this.executor = executor;
    }

    /**
     * 有事务时挂到 afterCommit，没有事务时立即投递：
     * 审核事务内同步外呼的话，AI 超时会把整笔审核一起回滚（ai-integration-plan §6.1）。
     */
    public void dispatchAfterCommit(Runnable job) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            submit(job);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                if (!submit(job)) {
                    // 提交后队列才满：串联行仍留在 status=0，由兜底任务重投，不在此处回滚
                    log.warn("[AI投递] 事务已提交但队列已满，本次交由兜底任务重投");
                }
            }
        });
    }

    /**
     * @return false 表示线程池队列已满，调用侧按 AiErrorCode.QUEUE_BUSY 处理
     */
    public boolean submit(Runnable job) {
        try {
            executor.execute(job);
            return true;
        } catch (RejectedExecutionException e) {
            log.warn("[AI投递] 队列已满，本次不投递: active={}, queue={}",
                    executor.getActiveCount(), executor.getQueueSize());
            return false;
        }
    }
}
