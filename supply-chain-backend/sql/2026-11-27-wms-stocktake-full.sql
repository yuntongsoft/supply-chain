-- ============================================================
-- 门店仓储（WMS）五期：全盘盘点（两阶段清点 + 漏盘按账面保留）
-- 日期：2026-11-27    分支：wms-dev
--
-- 执行方式（脚本可重复执行）：
--   mysql -uroot -p supply_chain < 2026-11-27-wms-stocktake-full.sql
--
-- 内容：
--   1) wms_stocktake_item.actual_qty 改为可空（NULL = 未盘）
--   2) wms_stocktake_order 新增 missed_items（漏盘项数，幂等新增）
--   3) 盘点单字段注释：类型不再「预留全盘」，状态补 4-盘点中
--   4) 演示数据：盘点中（部分已盘）与已生效（零差异）各一张，均不改库存
--
-- 约定：
--   - 全盘两阶段：门店发起即盘点中，按门店仓 quantity>0 的商品自动生成明细
--     （含调拨在途占用行，账面取可用量 quantity - locked_qty），门店分批保存实盘数量，
--     提交后才进入待审核，再由总部审核生效。
--   - 漏盘兜底：实盘数量为空的行按账面保留，审核时不改账、不写流水，只把差异归零，
--     单据记录未盘项数，提交时门店需确认。
--   - 同一门店同时只允许一张盘点中或待审核的全盘单；作废范围扩大到盘点中与待审核。
--   - 不新增菜单/动作码，沿用三期已授权的盘点单页面与 wmsStocktake:* 权限。
--   - 演示数据里的两张单都不产生库存变动，保证「库存行数量 = 流水累计」不变量不被种子破坏；
--     演示段整体放在事务里，按单号与「单据尚无明细」守卫跳过，重复执行不会重复生成。
-- ============================================================

-- ------------------------------------------------------------
-- 0) 依赖自检（先跑这段，看 status 列再往下执行）
-- ------------------------------------------------------------
SELECT dependency, status FROM (
    SELECT 1 AS ord, '三期表 wms_stocktake_order / wms_stocktake_item' AS dependency,
           IF((SELECT COUNT(*) FROM information_schema.tables
               WHERE table_schema = DATABASE()
                 AND table_name IN ('wms_stocktake_order', 'wms_stocktake_item')) = 2,
             'OK', 'MISSING：本库没跑过三期，先执行 2026-11-21-wms-stocktake.sql 再执行本脚本') AS status
    UNION ALL
    SELECT 2, '一期表 wms_inventory / wms_inventory_log',
           IF((SELECT COUNT(*) FROM information_schema.tables
               WHERE table_schema = DATABASE()
                 AND table_name IN ('wms_inventory', 'wms_inventory_log')) = 2,
             'OK', 'MISSING：全盘范围取门店仓在库行，先执行 2026-11-18-wms-inbound-inventory.sql')
    UNION ALL
    SELECT 3, '门店仓表 wms_warehouse',
           IF(EXISTS(SELECT 1 FROM information_schema.tables
                     WHERE table_schema = DATABASE() AND table_name = 'wms_warehouse'),
             'OK', 'MISSING：全盘按门店仓取范围，先执行一期脚本 2026-11-18-wms-inbound-inventory.sql')
    UNION ALL
    SELECT 4, '启用门店（store.status = 0）',
           IF(EXISTS(SELECT 1 FROM `store` WHERE deleted = 0 AND status = '0'),
             'OK', 'EMPTY：全盘功能不受影响，第 4 节演示单不生成')
    UNION ALL
    SELECT 5, '有在库商品的门店（wms_inventory.quantity > 0）',
           IF(EXISTS(SELECT 1 FROM `wms_inventory` WHERE deleted = 0 AND quantity > 0),
             'OK', 'EMPTY：全盘要按在库行生成明细，演示单不生成（功能不受影响）')
    UNION ALL
    SELECT 6, '角色 1 与 2（超级管理员 / 采购运营）',
           IF((SELECT COUNT(*) FROM `sys_role` WHERE id IN (1, 2) AND deleted = 0) = 2,
             'OK', 'WARN：不改权限也不影响本脚本，仅提示盘点审核角色可能缺失')
) d ORDER BY ord;

-- ------------------------------------------------------------
-- 1) 表结构调整
-- ------------------------------------------------------------
-- 1.1 实盘数量允许为空：全盘未盘行不写实盘，漏盘按账面保留
ALTER TABLE `wms_stocktake_item`
  MODIFY COLUMN `actual_qty` decimal(10, 2) NULL DEFAULT NULL COMMENT '实盘数量（NULL 表示未盘，0 表示盘空）';

-- 1.2 漏盘项数：MySQL 8 不支持 ADD COLUMN IF NOT EXISTS，用 information_schema 判断后动态执行
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `wms_stocktake_order` ADD COLUMN `missed_items` int NOT NULL DEFAULT 0 COMMENT ''未盘商品项数（全盘漏盘按账面保留）'' AFTER `total_items`',
    'SELECT 1')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'wms_stocktake_order'
    AND COLUMN_NAME = 'missed_items'
);
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 1.3 列注释：盘点类型不再预留全盘，状态补 4-盘点中
ALTER TABLE `wms_stocktake_order`
  MODIFY COLUMN `stocktake_type` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL DEFAULT '1' COMMENT '盘点类型: 0-全盘（按在库商品自动生成明细，漏盘按账面保留） 1-抽盘',
  MODIFY COLUMN `status` varchar(32) NOT NULL DEFAULT '0' COMMENT '状态: 0-待审核 1-已生效 2-已驳回 3-已作废 4-盘点中';

-- ------------------------------------------------------------
-- 2) 落库自检：两列必须已就位，否则后端全盘链路会报错
-- ------------------------------------------------------------
SELECT column_name, is_nullable, column_type, column_comment
FROM information_schema.COLUMNS
WHERE table_schema = DATABASE()
  AND table_name = 'wms_stocktake_item'
  AND column_name = 'actual_qty';

SELECT column_name, is_nullable, column_default, column_comment
FROM information_schema.COLUMNS
WHERE table_schema = DATABASE()
  AND table_name = 'wms_stocktake_order'
  AND column_name = 'missed_items';

-- ------------------------------------------------------------
-- 3) 演示数据准备
--    盘点中单优先放到「第二家有在库商品的门店」，避免把主演示门店的全盘发起入口锁住；
--    已生效（零差异）单放在第一家有在库商品的门店。
-- ------------------------------------------------------------
SET @demo_store_id = (SELECT v.store_id FROM `wms_inventory` v
    JOIN `store` s ON s.deleted = 0 AND s.id = v.store_id AND s.status = '0'
    WHERE v.deleted = 0 AND v.quantity > 0
    ORDER BY v.store_id, v.product_id LIMIT 1);
SET @demo_warehouse_id = (SELECT v.warehouse_id FROM `wms_inventory` v
    WHERE v.deleted = 0 AND v.store_id = @demo_store_id AND v.quantity > 0
    ORDER BY v.product_id LIMIT 1);
SET @demo_store_account_id = (SELECT a.id FROM `store_account` a
    WHERE a.deleted = 0 AND a.store_id = @demo_store_id ORDER BY a.id LIMIT 1);
SET @demo_store_account_name = (SELECT IFNULL(a.contact_name, a.account) FROM `store_account` a
    WHERE a.deleted = 0 AND a.store_id = @demo_store_id ORDER BY a.id LIMIT 1);

SET @demo_counting_store_id = (SELECT DISTINCT v.store_id FROM `wms_inventory` v
    JOIN `store` s ON s.deleted = 0 AND s.id = v.store_id AND s.status = '0'
    WHERE v.deleted = 0 AND v.quantity > 0 AND v.store_id <> IFNULL(@demo_store_id, 0)
    ORDER BY v.store_id LIMIT 1);
SET @demo_counting_warehouse_id = (SELECT v.warehouse_id FROM `wms_inventory` v
    WHERE v.deleted = 0 AND v.store_id = @demo_counting_store_id AND v.quantity > 0
    ORDER BY v.product_id LIMIT 1);
SET @demo_counting_account_id = (SELECT a.id FROM `store_account` a
    WHERE a.deleted = 0 AND a.store_id = @demo_counting_store_id ORDER BY a.id LIMIT 1);
SET @demo_counting_account_name = (SELECT IFNULL(a.contact_name, a.account) FROM `store_account` a
    WHERE a.deleted = 0 AND a.store_id = @demo_counting_store_id ORDER BY a.id LIMIT 1);

SET @demo_admin_id = (SELECT u.id FROM `sys_user` u WHERE u.deleted = 0 ORDER BY u.id LIMIT 1);
SET @demo_admin_name = (SELECT IFNULL(u.real_name, u.username) FROM `sys_user` u
    WHERE u.deleted = 0 ORDER BY u.id LIMIT 1);

START TRANSACTION;

-- 4.1 盘点中：门店发起全盘，最多生成 5 行明细，实盘先留空
INSERT IGNORE INTO `wms_stocktake_order`
    (`stocktake_no`, `warehouse_id`, `store_id`, `stocktake_type`, `source_type`, `total_items`, `missed_items`,
     `diff_items`, `profit_amount`, `loss_amount`, `diff_amount`, `check_date`, `effective_time`, `status`,
     `operator_id`, `operator_name`, `audit_id`, `audit_name`, `audit_time`, `audit_remark`, `remark`,
     `create_time`, `update_time`, `deleted`)
SELECT 'PDDEMO20261127001', @demo_counting_warehouse_id, @demo_counting_store_id, '0', 'store_submit', 0, 0,
       0, 0.00, 0.00, 0.00, CURDATE(), NULL, '4',
       @demo_counting_account_id, @demo_counting_account_name, NULL, NULL, NULL, '',
       '月度全盘进行中，已盘部分商品', NOW(), NOW(), 0
FROM DUAL WHERE @demo_counting_store_id IS NOT NULL AND @demo_counting_warehouse_id IS NOT NULL;

INSERT IGNORE INTO `wms_stocktake_item`
    (`stocktake_id`, `product_id`, `product_code`, `product_name`, `specification`, `unit`,
     `book_qty`, `actual_qty`, `diff_qty`, `unit_price`, `diff_amount`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT o.id, v.product_id, IFNULL(v.product_code, ''), IFNULL(v.product_name, ''), IFNULL(v.specification, ''), IFNULL(v.unit, ''),
       v.quantity - IFNULL(v.locked_qty, 0), NULL, 0.00, p.reference_price, 0.00, '', NOW(), NOW(), 0
FROM `wms_stocktake_order` o
JOIN `wms_inventory` v ON v.deleted = 0 AND v.warehouse_id = o.warehouse_id AND v.quantity > 0
LEFT JOIN `product` p ON p.deleted = 0 AND p.id = v.product_id
WHERE o.deleted = 0 AND o.`stocktake_no` = 'PDDEMO20261127001'
  AND NOT EXISTS (SELECT 1 FROM `wms_stocktake_item` i WHERE i.deleted = 0 AND i.stocktake_id = o.id)
ORDER BY v.product_id
LIMIT 5;

-- 把前 2 行标记为已盘（实盘 = 账面，零差异），演示「已盘 2 / 未盘 N」的进度
UPDATE `wms_stocktake_item` t
JOIN (
    SELECT i.id FROM `wms_stocktake_item` i
    JOIN `wms_stocktake_order` o ON o.deleted = 0 AND o.id = i.stocktake_id AND o.`stocktake_no` = 'PDDEMO20261127001'
    WHERE i.deleted = 0 AND i.actual_qty IS NULL
      AND NOT EXISTS (SELECT 1 FROM `wms_stocktake_item` x
                      WHERE x.deleted = 0 AND x.stocktake_id = o.id AND x.actual_qty IS NOT NULL)
    ORDER BY i.product_id LIMIT 2
) pick ON pick.id = t.id
SET t.actual_qty = t.book_qty, t.update_time = NOW();

-- 4.2 已生效：总部代登记全盘，全部商品实盘 = 账面，审核通过零差异，不改库存不写流水
INSERT IGNORE INTO `wms_stocktake_order`
    (`stocktake_no`, `warehouse_id`, `store_id`, `stocktake_type`, `source_type`, `total_items`, `missed_items`,
     `diff_items`, `profit_amount`, `loss_amount`, `diff_amount`, `check_date`, `effective_time`, `status`,
     `operator_id`, `operator_name`, `audit_id`, `audit_name`, `audit_time`, `audit_remark`, `remark`,
     `create_time`, `update_time`, `deleted`)
SELECT 'PDDEMO20261127002', @demo_warehouse_id, @demo_store_id, '0', 'store_submit', 0, 0,
       0, 0.00, 0.00, 0.00, CURDATE(), NOW(), '1',
       @demo_store_account_id, @demo_store_account_name, @demo_admin_id, @demo_admin_name, NOW(), '',
       '月度全盘无差异，已审核生效', NOW(), NOW(), 0
FROM DUAL WHERE @demo_store_id IS NOT NULL AND @demo_warehouse_id IS NOT NULL;

INSERT IGNORE INTO `wms_stocktake_item`
    (`stocktake_id`, `product_id`, `product_code`, `product_name`, `specification`, `unit`,
     `book_qty`, `actual_qty`, `diff_qty`, `unit_price`, `diff_amount`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT o.id, v.product_id, IFNULL(v.product_code, ''), IFNULL(v.product_name, ''), IFNULL(v.specification, ''), IFNULL(v.unit, ''),
       v.quantity - IFNULL(v.locked_qty, 0), v.quantity - IFNULL(v.locked_qty, 0), 0.00, p.reference_price, 0.00, '',
       NOW(), NOW(), 0
FROM `wms_stocktake_order` o
JOIN `wms_inventory` v ON v.deleted = 0 AND v.warehouse_id = o.warehouse_id AND v.quantity > 0
LEFT JOIN `product` p ON p.deleted = 0 AND p.id = v.product_id
WHERE o.deleted = 0 AND o.`stocktake_no` = 'PDDEMO20261127002'
  AND NOT EXISTS (SELECT 1 FROM `wms_stocktake_item` i WHERE i.deleted = 0 AND i.stocktake_id = o.id)
ORDER BY v.product_id
LIMIT 5;

-- 按明细回写两单的项数/漏盘数/差异汇总（重复执行也只会得到同一结果）
UPDATE `wms_stocktake_order` o
SET o.total_items = (SELECT COUNT(*) FROM `wms_stocktake_item` i
                     WHERE i.deleted = 0 AND i.stocktake_id = o.id),
    o.missed_items = (SELECT COUNT(*) FROM `wms_stocktake_item` i
                      WHERE i.deleted = 0 AND i.stocktake_id = o.id AND i.actual_qty IS NULL),
    o.update_time = NOW()
WHERE o.deleted = 0 AND o.`stocktake_no` IN ('PDDEMO20261127001', 'PDDEMO20261127002');

COMMIT;

-- 演示数据自检：0 条不是失败，只说明库里没有满足条件的在库商品
SELECT (SELECT COUNT(*) FROM `wms_stocktake_order`
        WHERE deleted = 0 AND `stocktake_no` IN ('PDDEMO20261127001', 'PDDEMO20261127002')) AS demo_orders,
       (SELECT COUNT(*) FROM `wms_inventory_log`
        WHERE deleted = 0 AND source_type = 'wms_stocktake_order'
          AND source_no IN ('PDDEMO20261127001', 'PDDEMO20261127002')) AS demo_logs,
       IF(@demo_store_id IS NULL,
          'SKIPPED：没有 quantity>0 的在库行，演示单不生成（功能不受影响）',
          IF(@demo_counting_store_id IS NULL,
             'PARTIAL：只有一家门店有在库商品，盘点中演示单未生成（已生效单已生成）',
             'OK：盘点中 / 已生效各 1 张，且都不产生库存流水')) AS demo_status;

-- ------------------------------------------------------------
-- 5) 校验（执行后手工核对，注释状态）
-- ------------------------------------------------------------
-- 盘点单状态分布：应能看到 4-盘点中
-- SELECT `status`, COUNT(*) AS cnt FROM `wms_stocktake_order` WHERE deleted = 0 GROUP BY `status`;
-- 全盘单的未盘项数应与「实盘为空」的明细行数一致
-- SELECT o.stocktake_no, o.total_items, o.missed_items,
--        (SELECT COUNT(*) FROM `wms_stocktake_item` i
--         WHERE i.deleted = 0 AND i.stocktake_id = o.id AND i.actual_qty IS NULL) AS null_rows
-- FROM `wms_stocktake_order` o
-- WHERE o.deleted = 0 AND o.stocktake_type = '0';
-- 演示单不应产生库存流水
-- SELECT COUNT(*) AS demo_logs FROM `wms_inventory_log`
-- WHERE deleted = 0 AND source_no IN ('PDDEMO20261127001', 'PDDEMO20261127002');
-- 账实核对：流水累计应等于库存行数量（与一期脚本同一条）
-- SELECT v.warehouse_id, v.product_id, v.quantity, IFNULL(SUM(l.change_qty), 0) AS log_sum
-- FROM `wms_inventory` v
-- LEFT JOIN `wms_inventory_log` l ON l.deleted = 0 AND l.warehouse_id = v.warehouse_id AND l.product_id = v.product_id
-- WHERE v.deleted = 0
-- GROUP BY v.warehouse_id, v.product_id, v.quantity
-- HAVING v.quantity <> IFNULL(SUM(l.change_qty), 0);
