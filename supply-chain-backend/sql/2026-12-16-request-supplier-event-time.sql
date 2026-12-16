-- ============================================================
-- 要货与入驻的归期事件列：报表不再按录入日归集这两个指标
--   1) purchase_request.submit_time 记门店提交要货的时刻。要货单只有门店端一处建单，
--      提交即落库，所以历史上这一列与 create_time 同值；分开存是为了让补录与
--      导入进来的单据能把归期落在真实提交日，而不是录入日
--   2) supplier.audit_time 只记入驻审核通过的时刻，驳回与待审核留空。
--      报表的「新增入驻」按这一列归期，待审核的申请不再混进本期入驻数
--   3) 存量回填：要货单全量按 create_time 回填；供应商只回填已通过的行，
--      审核动作没有留痕表，建档日是最接近的既成事实
--   4) 读取面统一用 COALESCE(事件列, create_time)，兜住「迁移已执行、旧进程还在写」
--      的间隙；重启后新写入都带事件列
-- 脚本幂等：加列查 information_schema 后动态 DDL，回填只补该列为空的行
-- ============================================================

SET NAMES utf8mb4;

-- ------------------------------------------------------------
-- 0) 依赖自检：两张表必须已由基线脚本创建
-- ------------------------------------------------------------
SELECT dependency, status FROM (
    SELECT 1 AS ord, 'purchase_request' AS dependency,
           IF((SELECT COUNT(*) FROM information_schema.TABLES
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_request') = 1,
              'OK', 'MISSING：先导入 supply_chain.sql 基线') AS status
    UNION ALL
    SELECT 2, 'supplier',
           IF((SELECT COUNT(*) FROM information_schema.TABLES
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'supplier') = 1,
              'OK', 'MISSING：先导入 supply_chain.sql 基线')
) t ORDER BY ord;

-- ------------------------------------------------------------
-- 1) 要货单的提交时刻
-- ------------------------------------------------------------
SET @has_request_table = (SELECT COUNT(*) FROM information_schema.TABLES
                          WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_request');
SET @ddl = IF(@has_request_table = 0,
  'SELECT ''SKIP：purchase_request 不存在，跳过 submit_time'' AS step_1_request_submit_time',
  IF((SELECT COUNT(*) FROM information_schema.COLUMNS
       WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_request'
         AND COLUMN_NAME = 'submit_time') = 0,
     'ALTER TABLE `purchase_request` ADD COLUMN `submit_time` datetime NULL '
       'COMMENT ''门店提交要货的时刻，期间归集依据'' AFTER `status`',
     'SELECT ''SKIP：purchase_request.submit_time 已存在'' AS step_1_request_submit_time'));
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ------------------------------------------------------------
-- 2) 存量要货单按建档时刻回填提交时刻
-- ------------------------------------------------------------
SET @ddl = IF(@has_request_table = 0,
  'SELECT ''SKIP：purchase_request 不存在，跳过 submit_time 回填'' AS step_2_request_backfill',
  'UPDATE `purchase_request` SET `submit_time` = `create_time` '
    'WHERE `submit_time` IS NULL AND `create_time` IS NOT NULL');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ------------------------------------------------------------
-- 3) 供应商的入驻通过时刻
-- ------------------------------------------------------------
SET @has_supplier_table = (SELECT COUNT(*) FROM information_schema.TABLES
                           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'supplier');
SET @ddl = IF(@has_supplier_table = 0,
  'SELECT ''SKIP：supplier 不存在，跳过 audit_time'' AS step_3_supplier_audit_time',
  IF((SELECT COUNT(*) FROM information_schema.COLUMNS
       WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'supplier'
         AND COLUMN_NAME = 'audit_time') = 0,
     'ALTER TABLE `supplier` ADD COLUMN `audit_time` datetime NULL '
       'COMMENT ''入驻审核通过的时刻，新增入驻归期依据'' AFTER `audit_status`',
     'SELECT ''SKIP：supplier.audit_time 已存在'' AS step_3_supplier_audit_time'));
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ------------------------------------------------------------
-- 4) 已通过的老档案按建档时刻回填入驻时刻，待审核与驳回留在空值不计入任何期间
-- ------------------------------------------------------------
SET @ddl = IF(@has_supplier_table = 0,
  'SELECT ''SKIP：supplier 不存在，跳过 audit_time 回填'' AS step_4_supplier_backfill',
  'UPDATE `supplier` SET `audit_time` = `create_time` '
    'WHERE `audit_time` IS NULL AND `audit_status` = ''1'' AND `create_time` IS NOT NULL');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ------------------------------------------------------------
-- 5) 落库结果自检：两列的填充数与仍为空的行数
-- ------------------------------------------------------------
SET @ddl = IF(@has_request_table = 0,
  'SELECT ''SKIP：purchase_request 不存在，跳过结果核对'' AS step_5_request_result',
  'SELECT ''purchase_request.submit_time'' AS object, COUNT(*) AS total, '
    'SUM(IF(`submit_time` IS NULL, 1, 0)) AS still_null, '
    'IF(SUM(IF(`submit_time` IS NULL, 1, 0)) = 0, ''OK'', '
    '''仍为空的行由旧进程写入或第 2 节未跑完'') AS note '
    'FROM `purchase_request`');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = IF(@has_supplier_table = 0,
  'SELECT ''SKIP：supplier 不存在，跳过结果核对'' AS step_5_supplier_result',
  'SELECT ''supplier.audit_time（仅已通过）'' AS object, COUNT(*) AS total, '
    'SUM(IF(`audit_time` IS NULL, 1, 0)) AS still_null, '
    'IF(SUM(IF(`audit_time` IS NULL, 1, 0)) = 0, ''OK'', ''重跑第 4 节'') AS note '
    'FROM `supplier` WHERE `audit_status` = ''1''');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ------------------------------------------------------------
-- 6) 校验（执行后手工核对，注释状态）
-- ------------------------------------------------------------
-- 待审核与驳回的供应商必须留在空值：
-- SELECT id, supplier_name, audit_status, audit_time FROM supplier WHERE deleted = 0;
-- 回填后按提交归期的月度要货单量（与门店统计页应一致）：
-- SELECT DATE_FORMAT(COALESCE(submit_time, create_time), '%Y-%m') AS ym, COUNT(*)
-- FROM purchase_request WHERE deleted = 0 GROUP BY ym ORDER BY ym;
