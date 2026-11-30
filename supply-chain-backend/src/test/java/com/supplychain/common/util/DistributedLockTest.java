package com.supplychain.common.util;

import com.supplychain.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 分布式锁模板的单元测试，覆盖锁键前缀、事务外校验与释放行为
 */
@ExtendWith(MockitoExtension.class)
class DistributedLockTest {

    @Mock
    private RedissonClient redissonClient;
    @Mock
    private RLock lock;

    @Test
    void executeWithLockShouldRunActionAndReleaseWhenAcquired() throws InterruptedException {
        when(redissonClient.getLock("supply-chain:lock:test")).thenReturn(lock);
        when(lock.tryLock(0, -1, TimeUnit.SECONDS)).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);

        AtomicBoolean executed = new AtomicBoolean(false);
        new DistributedLock(redissonClient).executeWithLock("test", "忙碌", () -> executed.set(true));

        assertTrue(executed.get());
        verify(lock).unlock();
    }

    @Test
    void executeWithLockShouldThrowWhenLockBusy() throws InterruptedException {
        when(redissonClient.getLock("supply-chain:lock:test")).thenReturn(lock);
        when(lock.tryLock(0, -1, TimeUnit.SECONDS)).thenReturn(false);

        AtomicBoolean executed = new AtomicBoolean(false);
        BusinessException exception = assertThrows(BusinessException.class,
                () -> new DistributedLock(redissonClient)
                        .executeWithLock("test", "询价单正在创建，请稍后重试", () -> executed.set(true)));

        assertEquals("LOCK_BUSY", exception.getErrorCode());
        assertEquals("询价单正在创建，请稍后重试", exception.getMessage());
        assertFalse(executed.get());
        verify(lock, never()).unlock();
    }

    @Test
    void tryExecuteWithLockShouldSkipWhenLockBusy() throws InterruptedException {
        when(redissonClient.getLock("supply-chain:lock:test")).thenReturn(lock);
        when(lock.tryLock(0, -1, TimeUnit.SECONDS)).thenReturn(false);

        AtomicBoolean executed = new AtomicBoolean(false);
        boolean acquired = new DistributedLock(redissonClient)
                .tryExecuteWithLock("test", () -> executed.set(true));

        assertFalse(acquired);
        assertFalse(executed.get());
        verify(lock, never()).unlock();
    }

    @Test
    void lockMustBeAcquiredOutsideTransaction() {
        try (MockedStatic<TransactionSynchronizationManager> transaction = mockStatic(
                TransactionSynchronizationManager.class)) {
            transaction.when(TransactionSynchronizationManager::isActualTransactionActive).thenReturn(true);

            AtomicBoolean executed = new AtomicBoolean(false);
            IllegalStateException exception = assertThrows(IllegalStateException.class,
                    () -> new DistributedLock(redissonClient)
                            .executeWithLock("test", "忙碌", () -> executed.set(true)));

            assertEquals("分布式锁必须在事务外获取: test", exception.getMessage());
            assertFalse(executed.get());
            verifyNoInteractions(redissonClient);
        }
    }

    @Test
    void releaseFailureShouldNotOverwriteBusinessResult() throws InterruptedException {
        when(redissonClient.getLock("supply-chain:lock:test")).thenReturn(lock);
        when(lock.tryLock(0, -1, TimeUnit.SECONDS)).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        when(lock.getName()).thenReturn("supply-chain:lock:test");
        org.mockito.Mockito.doThrow(new IllegalStateException("连接已断开")).when(lock).unlock();

        AtomicBoolean executed = new AtomicBoolean(false);
        new DistributedLock(redissonClient).executeWithLock("test", "忙碌", () -> executed.set(true));

        assertTrue(executed.get());
    }

    @Test
    void interruptWhileWaitingShouldRestoreFlagAndThrow() throws InterruptedException {
        when(redissonClient.getLock("supply-chain:lock:test")).thenReturn(lock);
        when(lock.tryLock(0, -1, TimeUnit.SECONDS)).thenThrow(new InterruptedException());

        BusinessException exception = assertThrows(BusinessException.class,
                () -> new DistributedLock(redissonClient).executeWithLock("test", "忙碌", () -> {
                }));

        assertEquals("LOCK_INTERRUPTED", exception.getErrorCode());
        assertTrue(Thread.currentThread().isInterrupted());
        Thread.interrupted();
    }
}