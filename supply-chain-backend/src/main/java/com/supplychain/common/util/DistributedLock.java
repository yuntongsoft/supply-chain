package com.supplychain.common.util;

import com.supplychain.common.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * 基于 Redis（Redisson）的分布式锁
 *
 * 锁与业务事务严格分层：在事务外获取锁，锁内开启并提交业务事务，事务提交后再释放锁。
 * 锁的读写不经过数据库，不与业务事务共用连接；租约由 Redisson 看门狗在线程存活期间自动续期。
 */
@Slf4j
@Component
public class DistributedLock {

    private static final String KEY_PREFIX = "supply-chain:lock:";

    private final RedissonClient redissonClient;

    public DistributedLock(RedissonClient redissonClient) {
        this.redissonClient = redissonClient;
    }

    /**
     * 获取锁后执行，未获取到锁时抛出业务异常
     */
    public void executeWithLock(String lockKey, String busyMessage, Runnable action) {
        RLock lock = acquire(lockKey, busyMessage);
        try {
            action.run();
        } finally {
            release(lock);
        }
    }

    /**
     * 获取锁后执行，未获取到锁时抛出业务异常
     */
    public <T> T executeWithLock(String lockKey, String busyMessage, Supplier<T> action) {
        RLock lock = acquire(lockKey, busyMessage);
        try {
            return action.get();
        } finally {
            release(lock);
        }
    }

    /**
     * 获取锁后执行，未获取到锁时直接跳过，供定时任务使用
     */
    public boolean tryExecuteWithLock(String lockKey, Runnable action) {
        RLock lock = acquireQuietly(lockKey);
        if (lock == null) {
            log.debug("[分布式锁] 锁已被占用，跳过执行，lockKey: {}", lockKey);
            return false;
        }
        try {
            action.run();
            return true;
        } finally {
            release(lock);
        }
    }

    private RLock acquire(String lockKey, String busyMessage) {
        RLock lock = acquireQuietly(lockKey);
        if (lock == null) {
            log.warn("[分布式锁] 锁已被占用，lockKey: {}", lockKey);
            throw new BusinessException("LOCK_BUSY", busyMessage);
        }
        return lock;
    }

    private RLock acquireQuietly(String lockKey) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("分布式锁必须在事务外获取: " + lockKey);
        }
        RLock lock = redissonClient.getLock(KEY_PREFIX + lockKey);
        try {
            // leaseTime 传 -1，由看门狗在业务未结束时自动续期，避免长事务中途锁过期
            return lock.tryLock(0, -1, TimeUnit.SECONDS) ? lock : null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException("LOCK_INTERRUPTED", "获取锁被中断，请重试");
        }
    }

    private void release(RLock lock) {
        try {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        } catch (Exception e) {
            // 看门狗失效或 Redis 不可用时锁会按 TTL 自动过期，不能反向覆盖业务结果
            log.warn("[分布式锁] 释放失败，lockKey: {}", lock.getName(), e);
        }
    }
}