package com.supplychain.common.util;

import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.HashMap;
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

    /** JDBC 模板，用于读写 sys_distributed_lock 锁表 */
    private final JdbcTemplate jdbcTemplate;

    /** 当前线程持有的锁，lockKey -> lockId，用于安全释放与同线程重入 */
    private final ThreadLocal<Map<String, String>> heldLocks = ThreadLocal.withInitial(HashMap::new);

    public DistributedLock(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * 尝试获取分布式锁
     * 
     * @param lockKey 锁的唯一标识（如：定时任务名称）
     * @param timeoutSeconds 锁超时时间（秒），防止死锁
     * @return 是否成功获取锁
     */
    public boolean tryLock(String lockKey, int timeoutSeconds) {
        // 同线程重复获取直接视为重入，避免自己阻塞自己
        Map<String, String> held = heldLocks.get();
        if (held.containsKey(lockKey)) {
            log.debug("[分布式锁] 重入锁，lockKey: {}", lockKey);
            return true;
        }

        String lockId = UUID.randomUUID().toString();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expireTime = now.plusSeconds(timeoutSeconds);

        try {
            // 尝试插入锁记录
            String sql = "INSERT INTO sys_distributed_lock (lock_key, lock_id, expire_time, create_time) VALUES (?, ?, ?, ?)";
            int rows = jdbcTemplate.update(sql, lockKey, lockId, expireTime, now);
            
            if (rows > 0) {
                held.put(lockKey, lockId);
                log.debug("[分布式锁] 成功获取锁，lockKey: {}, lockId: {}", lockKey, lockId);
                return true;
            }
        } catch (DuplicateKeyException e) {
            // 唯一索引冲突，说明锁已被其他实例占用
            log.debug("[分布式锁] 锁已被占用，lockKey: {}", lockKey);
        }

        // 检查锁是否过期，如果过期则更新
        String updateSql = "UPDATE sys_distributed_lock SET lock_id = ?, expire_time = ? WHERE lock_key = ? AND expire_time < ?";
        int rows = jdbcTemplate.update(updateSql, lockId, expireTime, lockKey, now);
        if (rows > 0) {
            held.put(lockKey, lockId);
            log.info("[分布式锁] 锁已过期，重新获取，lockKey: {}", lockKey);
            return true;
        }

        log.debug("[分布式锁] 获取锁失败，lockKey: {}", lockKey);
        return false;
    }

    /**
     * 释放分布式锁，仅删除当前线程持有的锁记录
     * 
     * @param lockKey 锁的唯一标识
     */
    public void unlock(String lockKey) {
        if (lockKey == null) {
            return;
        }
        Map<String, String> held = heldLocks.get();
        String lockId = held.remove(lockKey);
        if (held.isEmpty()) {
            heldLocks.remove();
        }
        if (lockId == null) {
            return;
        }
        try {
            String sql = "DELETE FROM sys_distributed_lock WHERE lock_key = ? AND lock_id = ?";
            jdbcTemplate.update(sql, lockKey, lockId);
            log.debug("[分布式锁] 释放锁成功，lockKey: {}", lockKey);
        } catch (Exception e) {
            log.error("[分布式锁] 释放锁失败，lockKey: {}", lockKey, e);
        }
    }

    /**
     * 执行带锁的任务（模板方法）
     * 
     * @param lockKey 锁的唯一标识
     * @param timeoutSeconds 锁超时时间（秒）
     * @param task 要执行的任务
     * @return 是否成功执行
     */
    public boolean executeWithLock(String lockKey, int timeoutSeconds, Runnable task) {
        if (!tryLock(lockKey, timeoutSeconds)) {
            log.warn("[分布式锁] 其他实例正在执行任务，跳过，lockKey: {}", lockKey);
            return false;
        }

        try {
            log.info("[分布式锁] 开始执行任务，lockKey: {}", lockKey);
            task.run();
            return true;
        } catch (Exception e) {
            log.error("[分布式锁] 任务执行异常，lockKey: {}", lockKey, e);
            throw e;
        } finally {
            unlock(lockKey);
            log.info("[分布式锁] 任务执行完成，lockKey: {}", lockKey);
        }
    }
}
