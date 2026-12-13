-- ============================================================
-- 批次与效期上线后的只读对账：核对库存行、流水、可用量与恢复额度
--   1) 本脚本只有 SELECT，可随时在生产库执行
--   2) 不挂进 docker-compose 的初始化目录：它是核对工具，不是迁移
--   3) 第 1 节给每类检查一行结论，非 OK 的行按第 2 节的明细定位
--   4) 空批次（batch_no 为空）是启用批次前的历史存量，允许存在；
--      「卖出即止」，不要求把存量拆成批次
-- 依赖：已执行 2026-12-12-wms-batch.sql 与 2026-12-13-wms-transfer-batch.sql
-- ============================================================

SET NAMES utf8mb4;

-- ------------------------------------------------------------
-- 0) 依赖自检：缺列缺表时先补跑迁移，后面的检查会因缺列报错
-- ------------------------------------------------------------
SELECT dependency, status FROM (
    SELECT 1 AS ord, '库存批次列（batch_no/available_qty/batch_key）' AS dependency,
           IF((SELECT COUNT(*) FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory'
                  AND COLUMN_NAME IN ('batch_no', 'available_qty', 'batch_key')) = 3,
              'OK', 'MISSING：先执行 2026-12-12-wms-batch.sql') AS status
    UNION ALL
    SELECT 2, '流水恢复列（source_item_id/restored_qty/batch_key）',
           IF((SELECT COUNT(*) FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory_log'
                  AND COLUMN_NAME IN ('source_item_id', 'restored_qty', 'batch_key')) = 3,
              'OK', 'MISSING：先执行 2026-12-12-wms-batch.sql')
    UNION ALL
    SELECT 3, '原批次恢复凭证表（wms_stock_restore_action）',
           IF(EXISTS(SELECT 1 FROM information_schema.TABLES
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_stock_restore_action'),
              'OK', 'MISSING：先执行 2026-12-12-wms-batch.sql')
) t ORDER BY ord;

-- ------------------------------------------------------------
-- 1) 对账总表：OK 以外的行按第 2 节明细定位
-- ------------------------------------------------------------
SELECT item, cnt, status FROM (
    SELECT 1 AS ord, '可用量≠数量−占用的库存行' AS item,
           (SELECT COUNT(*) FROM `wms_inventory`
             WHERE deleted = 0 AND `available_qty` <> `quantity` - `locked_qty`) AS cnt,
           IF((SELECT COUNT(*) FROM `wms_inventory`
                WHERE deleted = 0 AND `available_qty` <> `quantity` - `locked_qty`) = 0,
              'OK', '按第 2.1 节定位，重跑 2026-12-12-wms-batch.sql 第 1 节回填段') AS status
    UNION ALL
    SELECT 2, '账实不平的仓库/商品/批次组合',
           (SELECT COUNT(*) FROM (
                SELECT v.warehouse_id, v.product_id, v.batch_key, v.quantity,
                       IFNULL(SUM(l.change_qty), 0) AS log_sum
                FROM `wms_inventory` v
                LEFT JOIN `wms_inventory_log` l
                       ON l.deleted = 0 AND l.warehouse_id = v.warehouse_id
                      AND l.product_id = v.product_id AND l.batch_key = v.batch_key
                WHERE v.deleted = 0
                GROUP BY v.warehouse_id, v.product_id, v.batch_key, v.quantity
                HAVING v.quantity <> log_sum) x),
           IF((SELECT COUNT(*) FROM (
                SELECT v.warehouse_id, v.product_id, v.batch_key, v.quantity,
                       IFNULL(SUM(l.change_qty), 0) AS log_sum
                FROM `wms_inventory` v
                LEFT JOIN `wms_inventory_log` l
                       ON l.deleted = 0 AND l.warehouse_id = v.warehouse_id
                      AND l.product_id = v.product_id AND l.batch_key = v.batch_key
                WHERE v.deleted = 0
                GROUP BY v.warehouse_id, v.product_id, v.batch_key, v.quantity
                HAVING v.quantity <> log_sum) x) = 0,
              'OK', '按第 2.2 节定位，先查该维度的流水是否有漏写或重复')
    UNION ALL
    SELECT 3, '账面数量或可用量为负的库存行',
           (SELECT COUNT(*) FROM `wms_inventory`
             WHERE deleted = 0 AND (`quantity` < 0 OR `available_qty` < 0)),
           IF((SELECT COUNT(*) FROM `wms_inventory`
                WHERE deleted = 0 AND (`quantity` < 0 OR `available_qty` < 0)) = 0,
              'OK', '按第 2.3 节定位，先查该维度的出库/盘点流水')
    UNION ALL
    SELECT 4, '在途占用为负或超过账面数量的库存行',
           (SELECT COUNT(*) FROM `wms_inventory`
             WHERE deleted = 0 AND (`locked_qty` < 0 OR `locked_qty` > `quantity`)),
           IF((SELECT COUNT(*) FROM `wms_inventory`
                WHERE deleted = 0 AND (`locked_qty` < 0 OR `locked_qty` > `quantity`)) = 0,
              'OK', '按第 2.4 节定位，核对调拨在途单是否已收货或已作废')
    UNION ALL
    SELECT 5, '已恢复数量超过原出库数量的流水',
           (SELECT COUNT(*) FROM `wms_inventory_log`
             WHERE deleted = 0 AND `change_qty` < 0
               AND `restored_qty` IS NOT NULL AND `restored_qty` > -`change_qty`),
           IF((SELECT COUNT(*) FROM `wms_inventory_log`
                WHERE deleted = 0 AND `change_qty` < 0
                  AND `restored_qty` IS NOT NULL AND `restored_qty` > -`change_qty`) = 0,
              'OK', '按第 2.5 节定位，恢复额度只增不改，需人工核实')
    UNION ALL
    SELECT 6, '有来源明细但恢复额度未核实的出库流水',
           (SELECT COUNT(*) FROM `wms_inventory_log`
             WHERE deleted = 0 AND `change_qty` < 0
               AND `source_item_id` IS NOT NULL AND `restored_qty` IS NULL),
           IF((SELECT COUNT(*) FROM `wms_inventory_log`
                WHERE deleted = 0 AND `change_qty` < 0
                  AND `source_item_id` IS NOT NULL AND `restored_qty` IS NULL) = 0,
              'OK', '按第 2.6 节定位：回填段只补 source_item_id 为空的历史行，新链路产生的行要查出库扣减为何漏写')
    UNION ALL
    SELECT 7, '超过 1 天仍未完成的恢复动作（只提示）',
           (SELECT COUNT(*) FROM `wms_stock_restore_action`
             WHERE `restored_qty` IS NULL
               AND `create_time` < NOW() - INTERVAL 1 DAY),
           'INFO：正常在事务内完成；长期为 NULL 说明作废链路中断，需查后端日志'
    UNION ALL
    SELECT 8, '有批次号且商品设了保质期但未登记有效期的在库批次（只提示）',
           (SELECT COUNT(*) FROM `wms_inventory` v
              JOIN `product` p ON p.id = v.product_id AND p.deleted = 0
             WHERE v.deleted = 0 AND v.`batch_no` IS NOT NULL AND v.`batch_no` <> ''
               AND v.`expiry_date` IS NULL AND v.`quantity` > 0
               AND p.`valid_days` IS NOT NULL),
           'INFO：收货时生产日期可不填；核对是否漏录生产日期'
) t ORDER BY ord;

-- ------------------------------------------------------------
-- 2) 明细定位：总表非 OK 时逐条核对，按维度排序，最多 200 行
-- ------------------------------------------------------------
-- 2.1 可用量≠数量−占用
SELECT id, warehouse_id, store_id, product_id, batch_no, quantity, locked_qty, available_qty
FROM `wms_inventory`
WHERE deleted = 0 AND `available_qty` <> `quantity` - `locked_qty`
ORDER BY id
LIMIT 200;

-- 2.2 账实不平
SELECT v.warehouse_id, v.store_id, v.product_id, v.batch_no,
       v.quantity, IFNULL(SUM(l.change_qty), 0) AS log_sum,
       v.quantity - IFNULL(SUM(l.change_qty), 0) AS diff
FROM `wms_inventory` v
LEFT JOIN `wms_inventory_log` l
       ON l.deleted = 0 AND l.warehouse_id = v.warehouse_id
      AND l.product_id = v.product_id AND l.batch_key = v.batch_key
WHERE v.deleted = 0
GROUP BY v.warehouse_id, v.store_id, v.product_id, v.batch_no, v.batch_key, v.quantity
HAVING v.quantity <> log_sum
ORDER BY ABS(v.quantity - log_sum) DESC
LIMIT 200;

-- 2.3 负库存
SELECT id, warehouse_id, store_id, product_id, batch_no, quantity, locked_qty, available_qty
FROM `wms_inventory`
WHERE deleted = 0 AND (`quantity` < 0 OR `available_qty` < 0)
ORDER BY id
LIMIT 200;

-- 2.4 在途占用异常
SELECT id, warehouse_id, store_id, product_id, batch_no, quantity, locked_qty, available_qty
FROM `wms_inventory`
WHERE deleted = 0 AND (`locked_qty` < 0 OR `locked_qty` > `quantity`)
ORDER BY id
LIMIT 200;

-- 2.5 恢复额度超原出库量
SELECT id, warehouse_id, product_id, batch_no, change_qty, restored_qty,
       source_type, source_id, source_item_id
FROM `wms_inventory_log`
WHERE deleted = 0 AND `change_qty` < 0
  AND `restored_qty` IS NOT NULL AND `restored_qty` > -`change_qty`
ORDER BY id
LIMIT 200;

-- 2.6 恢复额度未核实
SELECT id, warehouse_id, product_id, batch_no, change_qty,
       source_type, source_id, source_item_id
FROM `wms_inventory_log`
WHERE deleted = 0 AND `change_qty` < 0
  AND `source_item_id` IS NOT NULL AND `restored_qty` IS NULL
ORDER BY id
LIMIT 200;

-- ------------------------------------------------------------
-- 3) 分布核对：期初存量、临期批次与恢复动作概览
-- ------------------------------------------------------------
-- 3.1 空批次期初存量：允许存在，卖出即止
SELECT COUNT(*) AS rows_cnt,
       IFNULL(SUM(quantity), 0) AS quantity_total,
       IFNULL(SUM(available_qty), 0) AS available_total
FROM `wms_inventory`
WHERE deleted = 0 AND (`batch_no` IS NULL OR `batch_no` = '');

-- 3.2 在库批次按有效期分档
SELECT CASE
           WHEN expiry_date < CURDATE() THEN '已过期'
           WHEN expiry_date <= CURDATE() + INTERVAL 7 DAY THEN '7 天内'
           WHEN expiry_date <= CURDATE() + INTERVAL 30 DAY THEN '30 天内'
           ELSE '30 天以后'
       END AS bucket,
       COUNT(*) AS batch_rows,
       IFNULL(SUM(quantity), 0) AS quantity_total
FROM `wms_inventory`
WHERE deleted = 0 AND `quantity` > 0 AND `expiry_date` IS NOT NULL
GROUP BY bucket
ORDER BY FIELD(bucket, '已过期', '7 天内', '30 天内', '30 天以后');

-- 3.3 最早到期的 20 个在库批次
SELECT warehouse_id, store_id, product_id, batch_no, production_date, expiry_date,
       quantity, available_qty
FROM `wms_inventory`
WHERE deleted = 0 AND `quantity` > 0 AND `expiry_date` IS NOT NULL
ORDER BY `expiry_date`, id
LIMIT 20;

-- 3.4 恢复动作概览：未完成 / 确无可恢复 / 已恢复
SELECT COUNT(*) AS total,
       SUM(restored_qty IS NULL) AS pending,
       SUM(restored_qty = 0) AS none_to_restore,
       SUM(restored_qty > 0) AS restored
FROM `wms_stock_restore_action`;
