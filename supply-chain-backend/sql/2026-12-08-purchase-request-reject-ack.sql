-- ============================================================
-- 门店驳回提醒的已读落点：首页「要货被驳回」待办要能自己清零
--   1) purchase_request.reject_ack_time 记录门店第一次查看驳回原因的时间。
--      驳回是终态，门店在那张单上没有后续动作，没有这个落点待办就只能一直挂着；
--      把「看过」记在前端本地缓存也不行，换设备或清缓存就会重新出现
--   2) 只加列不回填：历史驳回单在门店看过之前继续留在待办里，正是期望行为
-- 脚本幂等：列按 information_schema 判断后动态 DDL
-- ============================================================

SET NAMES utf8mb4;

-- ------------------------------------------------------------
-- 0) 依赖自检：要货单表必须已由基线脚本创建
-- ------------------------------------------------------------
SET @has_request_table = (SELECT COUNT(*) FROM information_schema.TABLES
                          WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_request');
SELECT IF(@has_request_table = 0,
          'SKIP：缺少 purchase_request，请先执行 supply_chain.sql',
          'OK：purchase_request 已存在') AS step_0_request_table_check;

-- ------------------------------------------------------------
-- 1) 门店已读驳回提醒的时间：为空即未读，首页待办按「未读」计数
-- ------------------------------------------------------------
SET @ddl = IF(@has_request_table = 0,
  'SELECT ''SKIP：purchase_request 不存在，跳过 reject_ack_time'' AS step_1_reject_ack_time',
  IF((SELECT COUNT(*) FROM information_schema.COLUMNS
       WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_request'
         AND COLUMN_NAME = 'reject_ack_time') = 0,
     'ALTER TABLE `purchase_request` ADD COLUMN `reject_ack_time` datetime NULL '
       'COMMENT ''门店查看驳回原因的时间，为空表示驳回提醒未读'' AFTER `status`',
     'SELECT ''SKIP：purchase_request.reject_ack_time 已存在'' AS step_1_reject_ack_time'));
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
