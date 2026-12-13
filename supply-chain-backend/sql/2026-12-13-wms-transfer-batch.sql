-- ============================================================
-- 十一期补丁：调拨批次流转，调拨明细记录实际搬运的批次
--   1) 审核调出时按先到期先出消耗调出仓批次，跨批次会把一条调拨明细拆成多行，
--      首行沿用原明细，其余批次插入子行；调入仓落到同一批次并携带生产日期/有效期/供应商，
--      批次与成本随货走
--   2) 在途占用按批次登记、按批次释放：先入后出时若不指定批次，
--      FEFO 可能锁住调入仓既有库存，收货解锁也会从别的批次释放
--   3) 历史调拨明细批次列为空，表示未分批或拆行前单据，展示为空、解锁按先到期先出兜底
-- 脚本幂等：加列查 information_schema，重复执行只输出 SKIP
-- ============================================================

SET NAMES utf8mb4;

-- ------------------------------------------------------------
-- 0) 依赖自检：只报状态不中断
-- ------------------------------------------------------------
SELECT dependency, status FROM (
    SELECT 1 AS ord, '调拨明细表与调拨单表' AS dependency,
           IF((SELECT COUNT(*) FROM information_schema.TABLES
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME IN ('wms_transfer_order', 'wms_transfer_item')) = 2,
              'OK', 'MISSING：先执行 2026-11-23-wms-transfer.sql') AS status
    UNION ALL
    SELECT 2, '库存批次列（wms_inventory.batch_no）',
           IF(EXISTS(SELECT 1 FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory'
                  AND COLUMN_NAME = 'batch_no'),
              'OK', 'MISSING：先执行 2026-12-12-wms-batch.sql')
) t ORDER BY ord;

-- ------------------------------------------------------------
-- 1) wms_transfer_item：实际调拨批次快照
-- ------------------------------------------------------------
SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `wms_transfer_item` ADD COLUMN `batch_no` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT ''实际调拨批次；空为未分批或拆行前单据'' AFTER `unit`',
        'SELECT ''SKIP：wms_transfer_item.batch_no 已存在'' AS skip_note')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_transfer_item' AND COLUMN_NAME = 'batch_no');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `wms_transfer_item` ADD COLUMN `production_date` date NULL DEFAULT NULL COMMENT ''批次生产日期快照'' AFTER `batch_no`',
        'SELECT ''SKIP：wms_transfer_item.production_date 已存在'' AS skip_note')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_transfer_item' AND COLUMN_NAME = 'production_date');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `wms_transfer_item` ADD COLUMN `expiry_date` date NULL DEFAULT NULL COMMENT ''批次有效期快照，调入仓按同一效期落账'' AFTER `production_date`',
        'SELECT ''SKIP：wms_transfer_item.expiry_date 已存在'' AS skip_note')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_transfer_item' AND COLUMN_NAME = 'expiry_date');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `wms_transfer_item` ADD COLUMN `supplier_id` bigint NULL DEFAULT NULL COMMENT ''批次原供应商快照，供调入仓批次追溯'' AFTER `expiry_date`',
        'SELECT ''SKIP：wms_transfer_item.supplier_id 已存在'' AS skip_note')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_transfer_item' AND COLUMN_NAME = 'supplier_id');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ------------------------------------------------------------
-- 2) 落库结果自检
-- ------------------------------------------------------------
SELECT 'wms_transfer_item 批次相关列数（应为 4：batch_no/production_date/expiry_date/supplier_id）' AS item,
       (SELECT COUNT(*) FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_transfer_item'
           AND COLUMN_NAME IN ('batch_no', 'production_date', 'expiry_date', 'supplier_id')) AS cnt,
       IF((SELECT COUNT(*) FROM information_schema.COLUMNS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_transfer_item'
              AND COLUMN_NAME IN ('batch_no', 'production_date', 'expiry_date', 'supplier_id')) = 4,
          'OK', '重跑第 1 节')
UNION ALL
SELECT '待审核调拨明细数（审核后按批次拆行，历史已完成单据保持空批次）',
       (SELECT COUNT(*) FROM `wms_transfer_item` i
          JOIN `wms_transfer_order` o ON o.id = i.transfer_id AND o.deleted = 0
         WHERE i.deleted = 0 AND o.status = '0'),
       'INFO：审核时若调出仓同一商品有多个批次，明细行数会增加';

-- ------------------------------------------------------------
-- 3) 校验（执行后手工核对，注释状态）
-- ------------------------------------------------------------
-- 拆行后的调拨明细批次分布
-- SELECT i.transfer_id, i.product_id, i.batch_no, i.expiry_date, i.transfer_qty
-- FROM wms_transfer_item i
-- WHERE i.deleted = 0 AND i.batch_no IS NOT NULL ORDER BY i.transfer_id, i.id;
