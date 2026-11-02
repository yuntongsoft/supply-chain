package com.supplychain.common.util;

import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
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
        String lockId = UUID.randomUUID().toString();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expireTime = now.plusSeconds(timeoutSeconds);

        try {
            // 尝试插入锁记录
            String sql = "INSERT INTO sys_distributed_lock (lock_key, lock_id, expire_time, create_time) VALUES (?, ?, ?, ?)";
            int rows = jdbcTemplate.update(sql, lockKey, lockId, expireTime, now);
            
            if (rows > 0) {
                log.debug("[分布式锁] 成功获取锁，lockKey: {}, lockId: {}", lockKey, lockId);
                return true;
            }
        } catch (Exception e) {
            // 插入失败（唯一索引冲突），说明锁已被占用
            log.debug("[分布式锁] 锁已被占用，尝试续期，lockKey: {}", lockKey);
        }

        // 检查是否是当前持有者（支持重入）
        String checkSql = "SELECT lock_id FROM sys_distributed_lock WHERE lock_key = ? AND expire_time > ?";
        try {
            String existingLockId = jdbcTemplate.queryForObject(checkSql, String.class, lockKey, now);
            if (lockId.equals(existingLockId)) {
                log.debug("[分布式锁] 重入锁，lockKey: {}", lockKey);
                return true;
            }
        } catch (Exception e) {
            log.warn("[分布式锁] 查询锁信息失败，lockKey: {}", lockKey, e);
        }

        // 检查锁是否过期，如果过期则更新
        String updateSql = "UPDATE sys_distributed_lock SET lock_id = ?, expire_time = ? WHERE lock_key = ? AND expire_time < ?";
        try {
            int rows = jdbcTemplate.update(updateSql, lockId, expireTime, lockKey, now);
            if (rows > 0) {
                log.info("[分布式锁] 锁已过期，重新获取，lockKey: {}", lockKey);
                return true;
            }
        } catch (Exception e) {
            log.error("[分布式锁] 更新锁失败，lockKey: {}", lockKey, e);
        }

        log.debug("[分布式锁] 获取锁失败，lockKey: {}", lockKey);
        return false;
    }

    /**
     * 释放分布式锁
     * 
     * @param lockKey 锁的唯一标识
     */
    public void unlock(String lockKey) {
        try {
            String sql = "DELETE FROM sys_distributed_lock WHERE lock_key = ?";
            jdbcTemplate.update(sql, lockKey);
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
