-- --------------------------------------------
-- 收货记录唯一索引修复脚本（2026-11-05）
-- 作用：
--   将 uk_order_store(order_id, store_id, deleted) 改为仅约束未删除记录的部分唯一索引。
-- 背景：
--   原索引把 deleted 作为普通索引列，逻辑删除后 deleted=1，
--   同一订单+门店第二次“异常解决”时会再次写入 deleted=1，
--   与已删除历史行冲突（ERROR 1062），导致整个异常处理事务回滚。
--   新索引对已删除行使用 NULL 表达式，NULL 不参与唯一性判定，
--   因此仍保证“同一订单+门店只有一条有效收货记录”，同时允许多条已删除历史记录。
-- 说明：幂等，可重复执行；需要 MySQL 8.0.13+（函数索引）
-- --------------------------------------------

SET @ddl = (
  SELECT IF(COUNT(*) > 0,
    'ALTER TABLE `receiving_record` DROP INDEX `uk_order_store`, ADD UNIQUE INDEX `uk_order_store` (`order_id`, `store_id`, (IF(`deleted` = 0, 0, NULL)))',
    'SELECT 1')
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'receiving_record'
    AND INDEX_NAME = 'uk_order_store'
    AND COLUMN_NAME = 'deleted'
);
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
