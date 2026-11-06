package com.supplychain.common.util;

import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;

/**
 * 基于 MySQL 的分布式锁工具类
 *
 * 使用场景：定时任务、多实例部署时的并发控制
 * 实现原理：通过数据库唯一索引 + SELECT FOR UPDATE 实现互斥锁
 *
 * @author supply-chain
 * @since 2026-06-06
 */
@Slf4j
@Component
public class DistributedLock {

    /** lock_key 列长度上限，超长业务标识落库前做摘要 */
    private static final int MAX_LOCK_KEY_LENGTH = 100;

    /** JDBC 模板，用于读写 sys_distributed_lock 锁表 */
    private final JdbcTemplate jdbcTemplate;

    /** 独立事务模板，供事务提交后删除锁记录使用 */
    private final TransactionTemplate newTransactionTemplate;

    /** 当前线程持有的锁，lockKey -> 持锁信息，用于安全释放与同线程重入计数 */
    private final ThreadLocal<Map<String, HeldLock>> heldLocks = ThreadLocal.withInitial(HashMap::new);

    /** 本线程持有的一把锁：lockId 用于安全删除，depth 记录重入次数 */
    private static final class HeldLock {
        private final String lockId;
        private int depth = 1;

        private HeldLock(String lockId) {
            this.lockId = lockId;
        }
    }

    public DistributedLock(JdbcTemplate jdbcTemplate, PlatformTransactionManager transactionManager) {
        this.jdbcTemplate = jdbcTemplate;
        this.newTransactionTemplate = new TransactionTemplate(transactionManager);
        this.newTransactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * 尝试获取分布式锁
     * 
     * @param lockKey 锁的唯一标识（如：定时任务名称）
     * @param timeoutSeconds 锁超时时间（秒），防止死锁
     * @return 是否成功获取锁
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean tryLock(String lockKey, int timeoutSeconds) {
        // 同线程重复获取累加重入次数，避免内层释放时把外层的锁删掉
        Map<String, HeldLock> held = heldLocks.get();
        HeldLock heldLock = held.get(lockKey);
        if (heldLock != null) {
            heldLock.depth++;
            log.debug("[分布式锁] 重入锁，lockKey: {}, depth: {}", lockKey, heldLock.depth);
            return true;
        }

        String storageKey = toStorageKey(lockKey);
        String lockId = UUID.randomUUID().toString();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expireTime = now.plusSeconds(timeoutSeconds);

        try {
            // 尝试插入锁记录
            String sql = "INSERT INTO sys_distributed_lock (lock_key, lock_id, expire_time, create_time) VALUES (?, ?, ?, ?)";
            int rows = jdbcTemplate.update(sql, storageKey, lockId, expireTime, now);
            
            if (rows > 0) {
                held.put(lockKey, new HeldLock(lockId));
                log.debug("[分布式锁] 成功获取锁，lockKey: {}, lockId: {}", lockKey, lockId);
                return true;
            }
        } catch (DuplicateKeyException e) {
            // 唯一索引冲突，说明锁已被其他实例占用
            log.debug("[分布式锁] 锁已被占用，lockKey: {}", lockKey);
        }

        // 检查锁是否过期，如果过期则更新
        String updateSql = "UPDATE sys_distributed_lock SET lock_id = ?, expire_time = ? WHERE lock_key = ? AND expire_time < ?";
        int rows = jdbcTemplate.update(updateSql, lockId, expireTime, storageKey, now);
        if (rows > 0) {
            held.put(lockKey, new HeldLock(lockId));
            log.info("[分布式锁] 锁已过期，重新获取，lockKey: {}", lockKey);
            return true;
        }

        log.debug("[分布式锁] 获取锁失败，lockKey: {}", lockKey);
        return false;
    }

    /**
     * 续期当前线程持有的锁，长事务在关键阶段前调用，避免业务未完成时锁先过期被其他实例抢占
     *
     * @param lockKey        锁的唯一标识
     * @param timeoutSeconds 续期后的有效期（秒）
     * @return 锁仍由当前线程持有时为 true
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean renew(String lockKey, int timeoutSeconds) {
        HeldLock heldLock = heldLocks.get().get(lockKey);
        if (heldLock == null) {
            return false;
        }
        String sql = "UPDATE sys_distributed_lock SET expire_time = ? WHERE lock_key = ? AND lock_id = ?";
        int rows = jdbcTemplate.update(sql, LocalDateTime.now().plusSeconds(timeoutSeconds),
                toStorageKey(lockKey), heldLock.lockId);
        if (rows == 0) {
            log.warn("[分布式锁] 续期失败，锁已不属于当前线程，lockKey: {}", lockKey);
            return false;
        }
        log.debug("[分布式锁] 续期成功，lockKey: {}, timeout: {}s", lockKey, timeoutSeconds);
        return true;
    }

    /**
     * 释放分布式锁，仅删除当前线程持有的锁记录
     *
     * 存在事务时延迟到事务结束后再删除：锁先释放而业务数据尚未提交，
     * 其他实例会重新拿到锁并读到旧数据，导致重复处理。
     *
     * @param lockKey 锁的唯一标识
     */
    public void unlock(String lockKey) {
        if (lockKey == null) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    releaseNow(lockKey);
                }
            });
            return;
        }
        releaseNow(lockKey);
    }

    /**
     * 立即删除锁记录
     */
    private void releaseNow(String lockKey) {
        Map<String, HeldLock> held = heldLocks.get();
        HeldLock heldLock = held.get(lockKey);
        if (heldLock == null) {
            return;
        }
        if (heldLock.depth > 1) {
            heldLock.depth--;
            log.debug("[分布式锁] 释放一层重入，lockKey: {}, depth: {}", lockKey, heldLock.depth);
            return;
        }
        held.remove(lockKey);
        if (held.isEmpty()) {
            heldLocks.remove();
        }
        String lockId = heldLock.lockId;
        try {
            String sql = "DELETE FROM sys_distributed_lock WHERE lock_key = ? AND lock_id = ?";
            Runnable delete = () -> jdbcTemplate.update(sql, toStorageKey(lockKey), lockId);
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                // 事务回调阶段旧连接仍绑定且 autoCommit 为 false，需另开事务提交删除
                newTransactionTemplate.executeWithoutResult(status -> delete.run());
            } else {
                delete.run();
            }
            log.debug("[分布式锁] 释放锁成功，lockKey: {}", lockKey);
        } catch (Exception e) {
            log.error("[分布式锁] 释放锁失败，lockKey: {}", lockKey, e);
        }
    }

    /**
     * lock_key 列为 varchar(100)，动态业务标识超长时取其 SHA-256 摘要，避免插入失败
     */
    private String toStorageKey(String lockKey) {
        if (lockKey.length() <= MAX_LOCK_KEY_LENGTH) {
            return lockKey;
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(lockKey.getBytes(StandardCharsets.UTF_8));
            return "sha256:" + HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 算法不可用", e);
        }
    }
}
