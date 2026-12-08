-- ============================================================
-- 总部直接采购：建单即待审核、审核后进入现有履约链、需求按量核销
--   1) purchase_order 补制单人与审核人列：基线里没有 create_by，审核若无主，
--      事后既查不到谁提的也查不到谁批的，驳回理由更没有落点
--   2) 状态新增 9-待审核 / 10-已驳回 / 11-已作废，存量单全部保持原值不回填：
--      历史单本来就是已生效的，回填反而会让它们从统计里消失
--   3) purchase_order_item.agg_item_id 是「哪张单买掉了哪条需求」的唯一依据，
--      没有它就只能在数据库里手改标记
--   4) demand_aggregate_item.purchased_quantity 用数量而不是状态位核销：
--      供应商现货不足只买一部分是常态，置成「已采购」会把剩余需求永久藏起来
--   5) inquiry_status 的 0/1/2 三值不动，purchased_quantity 达到 total_quantity 才置 2，
--      三端状态映射因此零改动
-- 脚本幂等：列按 information_schema 判断后动态 DDL，字典无唯一键用 WHERE NOT EXISTS，
--          菜单按 menu_code 定位且不写死主键
-- ============================================================

SET NAMES utf8mb4;

-- ------------------------------------------------------------
-- 0) 依赖自检：只报状态不中断
-- ------------------------------------------------------------
SELECT dependency, status FROM (
    SELECT 1 AS ord, 'purchase_order 与 purchase_order_item 表' AS dependency,
           IF((SELECT COUNT(*) FROM information_schema.TABLES
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME IN ('purchase_order', 'purchase_order_item')) = 2,
              'OK', 'MISSING：先执行 supply_chain.sql 基线') AS status
    UNION ALL
    SELECT 2, 'demand_aggregate_item 表（核销量的载体）',
           IF(EXISTS(SELECT 1 FROM information_schema.TABLES
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'demand_aggregate_item'),
              'OK', 'MISSING：先执行 supply_chain.sql 基线')
    UNION ALL
    SELECT 3, '字典分类 purchase_order_status',
           IF(EXISTS(SELECT 1 FROM sys_dict_category
                WHERE category_code = 'purchase_order_status' AND deleted = 0),
              'OK', 'MISSING：第 4 节的状态字典没有归属，管理端筛选项会是空的')
    UNION ALL
    SELECT 4, '采购履约菜单（menu_code = purchase_order）',
           IF(EXISTS(SELECT 1 FROM sys_menu WHERE menu_code = 'purchase_order' AND deleted = 0),
              'OK', 'MISSING：审核按钮没有父级，先执行 2026-11-01-menu-restructure.sql')
    UNION ALL
    SELECT 5, '角色 1 与 2（超级管理员 / 采购运营）',
           IF((SELECT COUNT(*) FROM sys_role WHERE id IN (1, 2) AND deleted = 0) = 2,
              'OK', 'MISSING：第 5 节的角色授权不会生效')
    UNION ALL
    SELECT 6, '已存在的直采列（重复执行时第 1 节会逐项跳过）',
           IF(EXISTS(SELECT 1 FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_order'
                  AND COLUMN_NAME = 'audit_id'),
              'EXISTS：脚本可重复执行', '未执行')
) d ORDER BY ord;

-- ------------------------------------------------------------
-- 1) purchase_order：制单人与审核人
--    自动定标生成的单 operator_* 留空，只有人工新建的单才写
-- ------------------------------------------------------------
-- pre_abnormal_status 是可选期次的列，不写 AFTER：押在它后面会让没跑那一期的库直接报错
SET @ddl = IF((SELECT COUNT(*) FROM information_schema.COLUMNS
               WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_order'
                 AND COLUMN_NAME = 'operator_id') = 0,
  'ALTER TABLE `purchase_order` ADD COLUMN `operator_id` bigint NULL '
    'COMMENT ''制单人ID（人工新建的采购单才写，自动定标单为空）''',
  'SELECT ''SKIP：purchase_order.operator_id 已存在'' AS step_1_operator_id');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = IF((SELECT COUNT(*) FROM information_schema.COLUMNS
               WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_order'
                 AND COLUMN_NAME = 'operator_name') = 0,
  'ALTER TABLE `purchase_order` ADD COLUMN `operator_name` varchar(50) NULL '
    'COMMENT ''制单人姓名'' AFTER `operator_id`',
  'SELECT ''SKIP：purchase_order.operator_name 已存在'' AS step_1_operator_name');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = IF((SELECT COUNT(*) FROM information_schema.COLUMNS
               WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_order'
                 AND COLUMN_NAME = 'audit_id') = 0,
  'ALTER TABLE `purchase_order` ADD COLUMN `audit_id` bigint NULL '
    'COMMENT ''审核人ID'' AFTER `operator_name`',
  'SELECT ''SKIP：purchase_order.audit_id 已存在'' AS step_1_audit_id');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = IF((SELECT COUNT(*) FROM information_schema.COLUMNS
               WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_order'
                 AND COLUMN_NAME = 'audit_name') = 0,
  'ALTER TABLE `purchase_order` ADD COLUMN `audit_name` varchar(50) NULL '
    'COMMENT ''审核人姓名'' AFTER `audit_id`',
  'SELECT ''SKIP：purchase_order.audit_name 已存在'' AS step_1_audit_name');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = IF((SELECT COUNT(*) FROM information_schema.COLUMNS
               WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_order'
                 AND COLUMN_NAME = 'audit_time') = 0,
  'ALTER TABLE `purchase_order` ADD COLUMN `audit_time` datetime NULL '
    'COMMENT ''审核时间'' AFTER `audit_name`',
  'SELECT ''SKIP：purchase_order.audit_time 已存在'' AS step_1_audit_time');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = IF((SELECT COUNT(*) FROM information_schema.COLUMNS
               WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_order'
                 AND COLUMN_NAME = 'audit_remark') = 0,
  'ALTER TABLE `purchase_order` ADD COLUMN `audit_remark` varchar(500) NULL DEFAULT '''' '
    'COMMENT ''审核意见（驳回时必填）'' AFTER `audit_time`',
  'SELECT ''SKIP：purchase_order.audit_remark 已存在'' AS step_1_audit_remark');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ------------------------------------------------------------
-- 2) purchase_order_item.agg_item_id
--    待审核期间就要落，否则驳回后无据可退、汇总页也说不出被谁买走
-- ------------------------------------------------------------
SET @ddl = IF((SELECT COUNT(*) FROM information_schema.COLUMNS
               WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_order_item'
                 AND COLUMN_NAME = 'agg_item_id') = 0,
  'ALTER TABLE `purchase_order_item` ADD COLUMN `agg_item_id` bigint NULL '
    'COMMENT ''核销的需求汇总明细ID（直接采购来自要货汇总时落，自由新建为空）'' AFTER `quote_item_id`',
  'SELECT ''SKIP：purchase_order_item.agg_item_id 已存在'' AS step_2_agg_item_id');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = IF((SELECT COUNT(*) FROM information_schema.STATISTICS
               WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_order_item'
                 AND INDEX_NAME = 'idx_agg_item') = 0,
  'ALTER TABLE `purchase_order_item` ADD INDEX `idx_agg_item`(`agg_item_id` ASC) USING BTREE',
  'SELECT ''SKIP：purchase_order_item.idx_agg_item 已存在'' AS step_2_idx_agg_item');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ------------------------------------------------------------
-- 3) demand_aggregate_item.purchased_quantity
--    DEFAULT 0 而不是 NULL：占用量要直接参与减法，NULL 会让整行需求凭空消失
-- ------------------------------------------------------------
SET @ddl = IF((SELECT COUNT(*) FROM information_schema.COLUMNS
               WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'demand_aggregate_item'
                 AND COLUMN_NAME = 'purchased_quantity') = 0,
  'ALTER TABLE `demand_aggregate_item` ADD COLUMN `purchased_quantity` decimal(10, 2) NOT NULL DEFAULT 0.00 '
    'COMMENT ''已占用数量（含待审核采购单），剩余需求 = total_quantity - 本列'' AFTER `total_quantity`',
  'SELECT ''SKIP：demand_aggregate_item.purchased_quantity 已存在'' AS step_3_purchased_quantity');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ------------------------------------------------------------
-- 4) 状态字典：9-待审核 10-已驳回 11-已作废
--    sys_dict_item 没有唯一键（只有主键与普通索引），只能按 category + value 判重
-- ------------------------------------------------------------
SET @po_status_dict = (SELECT `id` FROM `sys_dict_category`
                       WHERE `category_code` = 'purchase_order_status' AND `deleted` = 0 LIMIT 1);
SELECT IF(@po_status_dict IS NULL,
          'SKIP：purchase_order_status 字典分类不存在，状态选项未写入',
          CONCAT('OK：purchase_order_status category_id = ', @po_status_dict)) AS step_4_dict_check;

INSERT INTO `sys_dict_item`
    (`category_id`, `item_label`, `item_value`, `item_code`, `sort_order`, `status`, `remark`,
     `create_time`, `update_time`, `deleted`)
SELECT @po_status_dict, '待审核', '9', '9', 10, '0', '总部直接采购新建后、审核前的状态', NOW(), NOW(), 0
FROM DUAL WHERE @po_status_dict IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM `sys_dict_item`
                   WHERE `category_id` = @po_status_dict AND `item_value` = '9');

INSERT INTO `sys_dict_item`
    (`category_id`, `item_label`, `item_value`, `item_code`, `sort_order`, `status`, `remark`,
     `create_time`, `update_time`, `deleted`)
SELECT @po_status_dict, '已驳回', '10', '10', 11, '0', '审核未通过，不进入履约', NOW(), NOW(), 0
FROM DUAL WHERE @po_status_dict IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM `sys_dict_item`
                   WHERE `category_id` = @po_status_dict AND `item_value` = '10');

INSERT INTO `sys_dict_item`
    (`category_id`, `item_label`, `item_value`, `item_code`, `sort_order`, `status`, `remark`,
     `create_time`, `update_time`, `deleted`)
SELECT @po_status_dict, '已作废', '11', '11', 12, '0', '审核通过后未发货前作废，需求量已释放', NOW(), NOW(), 0
FROM DUAL WHERE @po_status_dict IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM `sys_dict_item`
                   WHERE `category_id` = @po_status_dict AND `item_value` = '11');

-- ------------------------------------------------------------
-- 5) 动作码：审核、作废
--    直采新建复用已有的 purchase_order_create：库里它就是一张采购单，
--    现在没有「只给询价不给直采」的分权诉求，多一个码只是多一条要维护的种子
-- ------------------------------------------------------------
UPDATE `sys_menu` SET deleted = 0, status = '0', update_time = NOW()
WHERE `menu_code` IN ('purchase_order_audit', 'purchase_order_void') AND deleted = 1;

SET @p_purchase_order = (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'purchase_order' AND deleted = 0 LIMIT 1);
SELECT IF(@p_purchase_order IS NULL,
          'SKIP：采购履约菜单不存在，审核与作废按钮未写入',
          CONCAT('OK：采购履约 menu_id = ', @p_purchase_order)) AS step_5_parent_check;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_purchase_order, '审核采购单', 'purchase_order_audit', 'button', NULL, NULL, NULL, NULL,
       'purchaseOrder:audit', 3, '1', '0', '采购履约-审核通过/驳回', NOW(), NOW(), 0
FROM DUAL WHERE @p_purchase_order IS NOT NULL;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_purchase_order, '作废采购单', 'purchase_order_void', 'button', NULL, NULL, NULL, NULL,
       'purchaseOrder:void', 4, '1', '0', '采购履约-未发货前作废并释放需求占用', NOW(), NOW(), 0
FROM DUAL WHERE @p_purchase_order IS NOT NULL;

UPDATE `sys_menu`
SET parent_id = IFNULL(@p_purchase_order, parent_id), menu_type = 'button', visible = '1',
    status = '0', deleted = 0, update_time = NOW()
WHERE `menu_code` IN ('purchase_order_audit', 'purchase_order_void');

SET @audit_menu_id = (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'purchase_order_audit' AND deleted = 0 LIMIT 1);
SET @void_menu_id = (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'purchase_order_void' AND deleted = 0 LIMIT 1);

INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT r.id, @audit_menu_id FROM `sys_role` r
WHERE r.id IN (1, 2) AND r.deleted = 0 AND @audit_menu_id IS NOT NULL;

INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT r.id, @void_menu_id FROM `sys_role` r
WHERE r.id IN (1, 2) AND r.deleted = 0 AND @void_menu_id IS NOT NULL;

-- ------------------------------------------------------------
-- 6) 落库结果自检
-- ------------------------------------------------------------
SELECT 'purchase_order 审核列（应为 6）' AS item,
       IF((SELECT COUNT(*) FROM information_schema.COLUMNS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_order'
              AND COLUMN_NAME IN ('operator_id', 'operator_name', 'audit_id',
                                  'audit_name', 'audit_time', 'audit_remark')) = 6,
          'OK', 'MISSING：重跑第 1 节') AS status
UNION ALL
SELECT 'purchase_order_item.agg_item_id 与索引',
       IF((SELECT COUNT(*) FROM information_schema.COLUMNS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_order_item'
              AND COLUMN_NAME = 'agg_item_id') = 1
          AND (SELECT COUNT(*) FROM information_schema.STATISTICS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_order_item'
              AND INDEX_NAME = 'idx_agg_item') >= 1,
          'OK', 'MISSING：重跑第 2 节')
UNION ALL
SELECT 'demand_aggregate_item.purchased_quantity（应 NOT NULL 且默认 0）',
       IF(EXISTS(SELECT 1 FROM information_schema.COLUMNS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'demand_aggregate_item'
              AND COLUMN_NAME = 'purchased_quantity'
              AND IS_NULLABLE = 'NO' AND COLUMN_DEFAULT = '0.00'),
          'OK', 'MISSING：重跑第 3 节')
UNION ALL
SELECT '状态字典（应为 9/10/11 三项）',
       IF((SELECT COUNT(*) FROM `sys_dict_item`
            WHERE `category_id` = @po_status_dict AND `item_value` IN ('9', '10', '11')
              AND `deleted` = 0) = 3,
          'OK', '检查第 0 节字典分类是否存在后重跑第 4 节')
UNION ALL
SELECT '动作码（应为 2）',
       IF((SELECT COUNT(*) FROM `sys_menu`
            WHERE `menu_code` IN ('purchase_order_audit', 'purchase_order_void')
              AND `deleted` = 0 AND `menu_type` = 'button') = 2,
          'OK', '重跑第 5 节')
UNION ALL
SELECT '授权角色（应为 2 个角色 × 2 个动作码 = 4 行）',
       IF((SELECT COUNT(*) FROM `sys_role_menu` rm
            JOIN `sys_menu` m ON m.id = rm.menu_id AND m.deleted = 0
           WHERE m.`menu_code` IN ('purchase_order_audit', 'purchase_order_void')
             AND rm.role_id IN (1, 2)) = 4,
          'OK', '检查角色 1/2 与第 5 节动作码是否都存在')
UNION ALL
SELECT '存量采购单状态未被改动（9/10/11 应为 0 行）',
       IF((SELECT COUNT(*) FROM `purchase_order` WHERE `status` IN ('9', '10', '11')) = 0,
          'OK', '异常：本脚本不写业务数据，出现新状态说明基线被污染');
