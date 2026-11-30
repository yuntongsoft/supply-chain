-- ============================================================
-- 七期：库存成本落账
--   1) wms_inventory_log 补 unit_cost / cost_amount，逐笔记录成本快照
--   2) 回填 wms_inventory.unit_cost（只补当前为 0 的行），按历史有效入库明细加权平均
--   3) 新增「库存成本」菜单 wms_cost 与 wmsCost:view 动作码
-- 脚本幂等：列按 information_schema 判断后动态 DDL，菜单按 menu_code 定位，不写死 sys_menu ID
-- ============================================================

-- ------------------------------------------------------------
-- 0) 依赖自检：仓储目录、库存表、流水表必须已由一期脚本写入
-- ------------------------------------------------------------
SET @wms_dir_id = (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'wms' AND `deleted` = 0 LIMIT 1);
SET @has_log_table = (SELECT COUNT(*) FROM information_schema.TABLES
                       WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory_log');

SELECT IF(@wms_dir_id IS NULL,
          'SKIP：缺少 deleted=0 的仓储目录，请先执行 2026-11-18-wms-inbound-inventory.sql',
          CONCAT('OK：仓储目录 menu_id = ', @wms_dir_id)) AS step_0_wms_dir_check;
SELECT IF(@has_log_table = 0,
          'SKIP：缺少 wms_inventory_log，请先执行 2026-11-18-wms-inbound-inventory.sql',
          'OK：wms_inventory_log 已存在') AS step_0_log_table_check;

-- ------------------------------------------------------------
-- 1) 流水成本列：单价保留 4 位与库存均价一致，金额保留 2 位带符号
--    表已存在时才发 ALTER，避免未跑一期脚本时整段中断
-- ------------------------------------------------------------
SET @ddl = IF(@has_log_table = 0,
  'SELECT ''SKIP：wms_inventory_log 不存在，跳过 unit_cost'' AS step_1_unit_cost',
  IF((SELECT COUNT(*) FROM information_schema.COLUMNS
       WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory_log'
         AND COLUMN_NAME = 'unit_cost') = 0,
     'ALTER TABLE `wms_inventory_log` ADD COLUMN `unit_cost` decimal(10, 4) NOT NULL DEFAULT 0.0000 '
       'COMMENT ''成本单价：入库取入账后的移动加权均价，出库取出库前均价'' AFTER `after_qty`',
     'SELECT ''SKIP：wms_inventory_log.unit_cost 已存在'' AS step_1_unit_cost'));
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = IF(@has_log_table = 0,
  'SELECT ''SKIP：wms_inventory_log 不存在，跳过 cost_amount'' AS step_1_cost_amount',
  IF((SELECT COUNT(*) FROM information_schema.COLUMNS
       WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory_log'
         AND COLUMN_NAME = 'cost_amount') = 0,
     'ALTER TABLE `wms_inventory_log` ADD COLUMN `cost_amount` decimal(14, 2) NOT NULL DEFAULT 0.00 '
       'COMMENT ''成本金额 = 变动数量 × 成本单价，入库为正、出库为负'' AFTER `unit_cost`',
     'SELECT ''SKIP：wms_inventory_log.cost_amount 已存在'' AS step_1_cost_amount'));
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 一期建列时注释写的是「本期不落账」，这里同步成实际含义
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
            'SELECT ''SKIP：缺少 wms_inventory.unit_cost，请先执行 2026-11-18-wms-inbound-inventory.sql'' AS step_1_comment',
            'ALTER TABLE `wms_inventory` MODIFY COLUMN `unit_cost` decimal(10, 4) NOT NULL DEFAULT 0.0000 '
              'COMMENT ''库存单位成本（移动加权平均）：入库按本次单价加权更新，出库按当前均价记账、均价不变''')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'wms_inventory'
    AND COLUMN_NAME = 'unit_cost');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ------------------------------------------------------------
-- 2) 回填库存均价：只处理 unit_cost 仍为 0 且有已入库单据的库存行
--    单价优先取入库明细的采购单价，缺失时回落到商品参考进价；
--    两侧都无价格的明细不参与加权，避免把均价摊薄成 0
-- ------------------------------------------------------------
SET @ddl = IF(
  (SELECT COUNT(*) FROM information_schema.TABLES
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME IN ('wms_inventory', 'wms_inbound_item', 'wms_inbound_order')) = 3,
  CONCAT(
    'UPDATE `wms_inventory` inv ',
    'JOIN ( ',
    'SELECT o.warehouse_id, i.product_id, ',
    'SUM(i.qualified_qty * COALESCE(NULLIF(i.unit_price, 0), p.reference_price, 0)) AS cost_amount, ',
    'SUM(CASE WHEN COALESCE(NULLIF(i.unit_price, 0), p.reference_price, 0) > 0 ',
    'THEN i.qualified_qty ELSE 0 END) AS cost_qty ',
    'FROM `wms_inbound_item` i ',
    'JOIN `wms_inbound_order` o ON o.id = i.inbound_id AND o.deleted = 0 AND o.status = ''2'' ',
    'LEFT JOIN `product` p ON p.id = i.product_id AND p.deleted = 0 ',
    'WHERE i.deleted = 0 AND i.qualified_qty > 0 ',
    'GROUP BY o.warehouse_id, i.product_id ',
    ') t ON t.warehouse_id = inv.warehouse_id AND t.product_id = inv.product_id ',
    'SET inv.unit_cost = ROUND(t.cost_amount / t.cost_qty, 4) ',
    'WHERE inv.deleted = 0 AND inv.unit_cost = 0 AND t.cost_qty > 0 AND t.cost_amount > 0'),
  'SELECT ''SKIP：缺少库存或入库明细表，请先执行 2026-11-18-wms-inbound-inventory.sql'' AS step_2_backfill');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ------------------------------------------------------------
-- 3) 菜单与授权：库存成本是纯查询页，只到菜单级动作码
--    uk_menu_code 会挡住逻辑删除后的重建，先把 deleted 置回再插
-- ------------------------------------------------------------
UPDATE `sys_menu` SET deleted = 0, status = '0', update_time = NOW()
WHERE `menu_code` = 'wms_cost' AND deleted = 1;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @wms_dir_id, '库存成本', 'wms_cost', 'menu', NULL, 'Coin', '/wms/cost', 'wms/cost/index', 'wmsCost:view',
       7, '0', '0', '门店库存成本、报损与盘盈亏成本', NOW(), NOW(), 0
FROM DUAL WHERE @wms_dir_id IS NOT NULL;

-- 已存在时刷新到与前端一致，并重新挂回仓储目录
UPDATE `sys_menu`
SET parent_id = IFNULL(@wms_dir_id, parent_id), menu_name = '库存成本', menu_type = 'menu', icon = 'Coin',
    path = '/wms/cost', component = 'wms/cost/index', permission = 'wmsCost:view', sort_order = 7,
    visible = '0', status = '0', remark = '门店库存成本、报损与盘盈亏成本',
    deleted = 0, update_time = NOW()
WHERE `menu_code` = 'wms_cost' AND @wms_dir_id IS NOT NULL;

INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT r.id, m.id FROM `sys_role` r
JOIN `sys_menu` m ON m.deleted = 0
    AND m.`menu_code` IN ('wms', 'wms_cost')
WHERE r.id IN (1, 2);

-- ------------------------------------------------------------
-- 4) 落库结果自检
-- ------------------------------------------------------------
SELECT '流水成本列数（应为 2）' AS item,
       (SELECT COUNT(*) FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory_log'
           AND COLUMN_NAME IN ('unit_cost', 'cost_amount')) AS cnt,
       IF((SELECT COUNT(*) FROM information_schema.COLUMNS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory_log'
              AND COLUMN_NAME IN ('unit_cost', 'cost_amount')) = 2,
          'OK', '重跑第 1 节') AS status
UNION ALL
SELECT '已回填成本的库存行',
       (SELECT COUNT(*) FROM `wms_inventory` WHERE deleted = 0 AND unit_cost > 0),
       '仅供核对；历史出库未按均价扣减，回填值按入库加权'
UNION ALL
SELECT '库存成本菜单行数（应为 1）',
       (SELECT COUNT(*) FROM `sys_menu`
         WHERE deleted = 0 AND menu_code = 'wms_cost' AND permission = 'wmsCost:view'),
       IF((SELECT COUNT(*) FROM `sys_menu`
            WHERE deleted = 0 AND menu_code = 'wms_cost' AND permission = 'wmsCost:view') = 1,
          'OK', '重跑第 3 节')
UNION ALL
SELECT '角色 1/2 的仓储与成本菜单授权行数（应为 4）',
       (SELECT COUNT(*) FROM `sys_role_menu` rm
         JOIN `sys_menu` m ON m.id = rm.menu_id AND m.deleted = 0
         WHERE rm.role_id IN (1, 2) AND m.`menu_code` IN ('wms', 'wms_cost')),
       IF((SELECT COUNT(*) FROM `sys_role_menu` rm
            JOIN `sys_menu` m ON m.id = rm.menu_id AND m.deleted = 0
            WHERE rm.role_id IN (1, 2) AND m.`menu_code` IN ('wms', 'wms_cost')) = 4,
          'OK', '重跑第 3 节授权段');

-- 5) 报表聚合冒烟：用与 Mapper 相同的 CASE/IFNULL 聚合跑一遍，验证列与语法可执行
SET @smoke = IF(
  (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory_log'
      AND COLUMN_NAME IN ('unit_cost', 'cost_amount')) = 2,
  'SELECT ''报表聚合行数'' AS item, COUNT(*) AS cnt, ''OK'' AS status FROM (SELECT store_id, product_id, IFNULL(SUM(CASE WHEN change_qty > 0 THEN cost_amount ELSE 0 END), 0) AS inbound_cost, IFNULL(SUM(CASE WHEN change_qty < 0 THEN -cost_amount ELSE 0 END), 0) AS outbound_cost FROM `wms_inventory_log` WHERE deleted = 0 GROUP BY store_id, product_id) t',
  'SELECT ''报表聚合行数'' AS item, 0 AS cnt, ''跳过：成本列缺失'' AS status');
PREPARE stmt FROM @smoke; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 菜单落库结果：应看到 仓储目录 + 库存成本 两行，granted_roles 至少含 1 与 2
SELECT m.menu_code, m.id AS menu_id, m.parent_id, m.menu_type, m.permission,
       (SELECT GROUP_CONCAT(r.id ORDER BY r.id) FROM `sys_role_menu` rm
         JOIN `sys_role` r ON r.id = rm.role_id WHERE rm.menu_id = m.id) AS granted_roles
FROM `sys_menu` m
WHERE m.deleted = 0
  AND m.menu_code IN ('wms', 'wms_cost')
ORDER BY m.menu_type DESC, m.sort_order;
