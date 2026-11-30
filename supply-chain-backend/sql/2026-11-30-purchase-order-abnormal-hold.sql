-- ============================================================
-- 履约异常解除后恢复履约阶段
--   1) purchase_order 增加 pre_abnormal_status：首次上报异常时记录订单所处阶段，
--      异常全部解除后回到该阶段，避免未发货订单被误算成「部分收货(7)」
-- 脚本幂等：列按 information_schema 判断后动态 DDL
-- ============================================================

-- ------------------------------------------------------------
-- 0) 依赖自检：采购单表必须已由基线脚本创建
-- ------------------------------------------------------------
SET @has_order_table = (SELECT COUNT(*) FROM information_schema.TABLES
                        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_order');
SELECT IF(@has_order_table = 0,
          'SKIP：缺少 purchase_order，请先执行 supply_chain.sql',
          'OK：purchase_order 已存在') AS step_0_order_table_check;

-- ------------------------------------------------------------
-- 1) 异常前阶段列：只记录未进入收货环节的阶段（0-待配送 ~ 4-门店待收货），
--    异常全部解除后由状态推进器回写到该列并清空
-- ------------------------------------------------------------
SET @ddl = IF(@has_order_table = 0,
  'SELECT ''SKIP：purchase_order 不存在，跳过 pre_abnormal_status'' AS step_1_pre_abnormal_status',
  IF((SELECT COUNT(*) FROM information_schema.COLUMNS
       WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_order'
         AND COLUMN_NAME = 'pre_abnormal_status') = 0,
     'ALTER TABLE `purchase_order` ADD COLUMN `pre_abnormal_status` varchar(32) NULL '
       'COMMENT ''异常前履约阶段，异常全部解除后回到该阶段'' AFTER `status`',
     'SELECT ''SKIP：purchase_order.pre_abnormal_status 已存在'' AS step_1_pre_abnormal_status'));
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
