-- ============================================================
-- 分布式锁收尾：删除 MySQL 锁表 sys_distributed_lock
--   分布式锁已全部迁移到 Redis（Redisson），代码中不再有该表的实体与 Mapper，
--   表内历史锁记录没有业务含义，可直接丢弃
-- 脚本幂等：表不存在时跳过
-- ============================================================

-- ------------------------------------------------------------
-- 0) 依赖自检：先确认代码版本已切到 Redis 锁，再执行本脚本
-- ------------------------------------------------------------
SELECT IF(COUNT(*) = 0,
          'SKIP：sys_distributed_lock 不存在，无需处理',
          'OK：sys_distributed_lock 存在，准备删除') AS step_0_lock_table_check
FROM information_schema.TABLES
WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_distributed_lock';

-- ------------------------------------------------------------
-- 1) 删除锁表
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `sys_distributed_lock`;

SELECT IF(COUNT(*) = 0,
          'OK：sys_distributed_lock 已删除',
          'FAIL：sys_distributed_lock 仍存在') AS step_1_drop_result
FROM information_schema.TABLES
WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_distributed_lock';