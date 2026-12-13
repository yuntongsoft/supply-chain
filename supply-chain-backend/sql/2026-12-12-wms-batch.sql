-- ============================================================
-- 十一期 批次与保质期：库存批次维度、FEFO 出库、原批次恢复凭证、临期预警
--   1) 批次是库存行的新维度，不另建 wms_inventory_batch：
--      uk_inventory 由「仓库+商品」扩成「仓库+商品+批次」，batch_no 为空的行
--      用生成列 batch_key（NULL→''）参与唯一索引，历史行天然落在空批次上。
--      批次号由系统在入库时生成，用户不维护批次，也不设系统级开关；
--      历史库存留在空批次，卖出即止，不做停业期初重算
--   2) available_qty 落列（数量−在途占用），出库与调拨按它校验；
--      此前由读取面现算，批次拆行后同一个商品有多行，聚合与并发扣减都需要列上口径
--   3) 成本按批次移动加权：各批次独立均价，出库取该批次出库前均价；
--      同一单据跨批次出库时，按批次逐行写流水，成本金额相加
--   4) 有效期按 FEFO 消费：先到期先出，无有效期的批次排在最后；
--      收货时由 product.valid_days + 生产日期推算，手工批次可不填日期
--   5) 退货与作废回到原出库批次：流水 source_item_id 指向原单据明细，
--      restored_qty 记该行已恢复额度（0 表示尚未恢复），wms_stock_restore_action
--      以 action_key 去重，同一作废动作重放不会二次回补
--   6) 本期不出 pending_qty（待上架）、location_id/sku_id（库位与规格）三列，
--      除批次相关列外，库存表结构不改动
-- 脚本幂等：建表 IF NOT EXISTS，加列查 information_schema，索引按 STATISTICS 分支，
--          菜单按 menu_code 定位，回填只补 source_item_id 为空的行
-- ============================================================

SET NAMES utf8mb4;

-- ------------------------------------------------------------
-- 0) 依赖自检：只报状态不中断
-- ------------------------------------------------------------
SELECT dependency, status FROM (
    SELECT 1 AS ord, 'WMS 基线表（库存/流水/入库/出库/盘点明细）' AS dependency,
           IF((SELECT COUNT(*) FROM information_schema.TABLES
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME IN ('wms_inventory', 'wms_inventory_log', 'wms_inbound_item',
                                     'wms_outbound_item', 'wms_stocktake_item')) = 5,
              'OK', 'MISSING：先执行 2026-11-18/19/21 期次脚本') AS status
    UNION ALL
    SELECT 2, '收货明细与中转仓表',
           IF((SELECT COUNT(*) FROM information_schema.TABLES
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME IN ('receiving_item', 'wms_warehouse')) = 2,
              'OK', 'MISSING：先导入 supply_chain.sql 基线')
    UNION ALL
    SELECT 3, '单价精度已收敛（wms_inventory.unit_cost 应为 decimal(12,4)）',
           IF(EXISTS(SELECT 1 FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory'
                  AND COLUMN_NAME = 'unit_cost' AND COLUMN_TYPE = 'decimal(12,4)'),
              'OK', 'MISSING：先执行 2026-12-09-money-precision.sql')
    UNION ALL
    SELECT 4, '销售明细表 sale_order_item.order_id（存量销售流水回填的来源）',
           IF(EXISTS(SELECT 1 FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sale_order_item'
                  AND COLUMN_NAME = 'order_id'),
              'OK', 'MISSING：先执行 2026-11-30-sales.sql；第 7 节会跳过销售流水回填')
    UNION ALL
    SELECT 5, '仓储菜单目录（menu_code = wms，临期预警挂在其下）',
           IF(EXISTS(SELECT 1 FROM sys_menu WHERE menu_code = 'wms' AND deleted = 0),
              'OK', 'MISSING：先补跑 2026-11-18-wms-inbound-inventory.sql 第 4 节')
    UNION ALL
    SELECT 6, '角色 1 与 2（超级管理员 / 采购运营）',
           IF((SELECT COUNT(*) FROM sys_role WHERE id IN (1, 2) AND deleted = 0) = 2,
              'OK', 'MISSING：第 6 节的角色授权不会生效')
    UNION ALL
    SELECT 7, 'sys_menu 的 menu_code 唯一索引（幂等种子依赖它）',
           IF(EXISTS(SELECT 1 FROM information_schema.STATISTICS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_menu'
                  AND INDEX_NAME = 'uk_menu_code'),
              'OK', 'MISSING：先执行 2026-11-05-rbac-index-password.sql')
    UNION ALL
    SELECT 8, '待回填的出库流水（有明细可对应的报损/退供/领用/其他出库与销售出库）',
           (SELECT CONCAT(
                   (SELECT COUNT(*) FROM wms_inventory_log
                     WHERE deleted = 0 AND source_type = 'wms_outbound_order'
                       AND change_type IN ('7', '10', '11', '12') AND change_qty < 0),
                   ' / ',
                   (SELECT COUNT(*) FROM wms_inventory_log
                     WHERE deleted = 0 AND source_type = 'sale_order'
                       AND change_type = '15' AND change_qty < 0)))
) t ORDER BY ord;

-- ------------------------------------------------------------
-- 1) wms_inventory：批次维度、可用量列、有效期与来源供应商
-- ------------------------------------------------------------
SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `wms_inventory` ADD COLUMN `batch_no` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT ''批次号，空为未分批（历史行与不记批次的手工入库）'' AFTER `product_id`',
        'SELECT ''SKIP：wms_inventory.batch_no 已存在'' AS skip_note')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory' AND COLUMN_NAME = 'batch_no');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `wms_inventory` ADD COLUMN `available_qty` decimal(10, 2) NOT NULL DEFAULT 0.00 COMMENT ''可用数量 = 数量 − 在途占用，出库与调拨按此校验'' AFTER `locked_qty`',
        'SELECT ''SKIP：wms_inventory.available_qty 已存在'' AS skip_note')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory' AND COLUMN_NAME = 'available_qty');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `wms_inventory` ADD COLUMN `production_date` date NULL DEFAULT NULL COMMENT ''生产日期，批次入库时记录'' AFTER `unit_cost`',
        'SELECT ''SKIP：wms_inventory.production_date 已存在'' AS skip_note')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory' AND COLUMN_NAME = 'production_date');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `wms_inventory` ADD COLUMN `expiry_date` date NULL DEFAULT NULL COMMENT ''有效期至，FEFO 按此升序消费，空值排最后'' AFTER `production_date`',
        'SELECT ''SKIP：wms_inventory.expiry_date 已存在'' AS skip_note')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory' AND COLUMN_NAME = 'expiry_date');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `wms_inventory` ADD COLUMN `supplier_id` bigint NULL DEFAULT NULL COMMENT ''入库来源供应商，供批次追溯'' AFTER `expiry_date`',
        'SELECT ''SKIP：wms_inventory.supplier_id 已存在'' AS skip_note')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory' AND COLUMN_NAME = 'supplier_id');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 生成列只参与唯一索引，实体不映射；历史行 batch_no 为 NULL，batch_key 落成空串
SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `wms_inventory` ADD COLUMN `batch_key` varchar(50) GENERATED ALWAYS AS (IFNULL(`batch_no`, '''')) STORED COMMENT ''批次归一键(NULL→空串)，供唯一索引使用''',
        'SELECT ''SKIP：wms_inventory.batch_key 已存在'' AS skip_note')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory' AND COLUMN_NAME = 'batch_key');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 唯一索引重建：没有该索引就建，旧口径（缺 batch_key）先删后建，已含批次则跳过
SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `wms_inventory` ADD UNIQUE INDEX `uk_inventory`(`warehouse_id` ASC, `product_id` ASC, `batch_key` ASC, (IF(`deleted` = 0, 0, NULL)))',
        IF(SUM(`COLUMN_NAME` = 'batch_key') > 0,
           'SELECT ''SKIP：uk_inventory 已含 batch_key'' AS skip_note',
           'ALTER TABLE `wms_inventory` DROP INDEX `uk_inventory`, ADD UNIQUE INDEX `uk_inventory`(`warehouse_id` ASC, `product_id` ASC, `batch_key` ASC, (IF(`deleted` = 0, 0, NULL)))'))
    FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory' AND INDEX_NAME = 'uk_inventory');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `wms_inventory` ADD INDEX `idx_expiry`(`expiry_date` ASC)',
        'SELECT ''SKIP：wms_inventory.idx_expiry 已存在'' AS skip_note')
    FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory' AND INDEX_NAME = 'idx_expiry');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 存量行可用量回填：只改与现算值不一致的行，重跑不重复更新
UPDATE `wms_inventory`
SET `available_qty` = `quantity` - `locked_qty`
WHERE `deleted` = 0 AND `available_qty` <> `quantity` - `locked_qty`;

-- ------------------------------------------------------------
-- 2) wms_inventory_log：批次快照、恢复凭证与对账维度
-- ------------------------------------------------------------
SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `wms_inventory_log` ADD COLUMN `batch_no` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT ''批次号快照'' AFTER `unit`',
        'SELECT ''SKIP：wms_inventory_log.batch_no 已存在'' AS skip_note')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory_log' AND COLUMN_NAME = 'batch_no');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `wms_inventory_log` ADD COLUMN `production_date` date NULL DEFAULT NULL COMMENT ''生产日期快照'' AFTER `batch_no`',
        'SELECT ''SKIP：wms_inventory_log.production_date 已存在'' AS skip_note')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory_log' AND COLUMN_NAME = 'production_date');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `wms_inventory_log` ADD COLUMN `expiry_date` date NULL DEFAULT NULL COMMENT ''有效期快照'' AFTER `production_date`',
        'SELECT ''SKIP：wms_inventory_log.expiry_date 已存在'' AS skip_note')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory_log' AND COLUMN_NAME = 'expiry_date');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `wms_inventory_log` ADD COLUMN `supplier_id` bigint NULL DEFAULT NULL COMMENT ''原供应商快照'' AFTER `expiry_date`',
        'SELECT ''SKIP：wms_inventory_log.supplier_id 已存在'' AS skip_note')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory_log' AND COLUMN_NAME = 'supplier_id');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `wms_inventory_log` ADD COLUMN `source_item_id` bigint NULL DEFAULT NULL COMMENT ''来源单据明细ID；出库流水指向原明细，退货按此回到原批次'' AFTER `source_no`',
        'SELECT ''SKIP：wms_inventory_log.source_item_id 已存在'' AS skip_note')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory_log' AND COLUMN_NAME = 'source_item_id');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `wms_inventory_log` ADD COLUMN `restored_qty` decimal(10, 2) NULL DEFAULT NULL COMMENT ''该流水已恢复数量；NULL 表示历史行额度未核实，0 表示有明细可恢复但尚未恢复'' AFTER `source_item_id`',
        'SELECT ''SKIP：wms_inventory_log.restored_qty 已存在'' AS skip_note')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory_log' AND COLUMN_NAME = 'restored_qty');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `wms_inventory_log` ADD COLUMN `original_log_id` bigint NULL DEFAULT NULL COMMENT ''恢复关联的原出库流水ID'' AFTER `restored_qty`',
        'SELECT ''SKIP：wms_inventory_log.original_log_id 已存在'' AS skip_note')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory_log' AND COLUMN_NAME = 'original_log_id');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `wms_inventory_log` ADD COLUMN `restore_action_id` bigint NULL DEFAULT NULL COMMENT ''恢复动作ID，与 original_log_id 组成同一动作唯一约束'' AFTER `original_log_id`',
        'SELECT ''SKIP：wms_inventory_log.restore_action_id 已存在'' AS skip_note')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory_log' AND COLUMN_NAME = 'restore_action_id');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `wms_inventory_log` ADD COLUMN `batch_key` varchar(50) GENERATED ALWAYS AS (IFNULL(`batch_no`, '''')) VIRTUAL COMMENT ''批次归一键(NULL→空串)，对账维度索引用''',
        'SELECT ''SKIP：wms_inventory_log.batch_key 已存在'' AS skip_note')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory_log' AND COLUMN_NAME = 'batch_key');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `wms_inventory_log` ADD UNIQUE INDEX `uk_restore_log_action`(`original_log_id` ASC, `restore_action_id` ASC)',
        'SELECT ''SKIP：wms_inventory_log.uk_restore_log_action 已存在'' AS skip_note')
    FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory_log' AND INDEX_NAME = 'uk_restore_log_action');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `wms_inventory_log` ADD INDEX `idx_restore_source`(`source_type` ASC, `source_id` ASC, `source_item_id` ASC, `id` ASC)',
        'SELECT ''SKIP：wms_inventory_log.idx_restore_source 已存在'' AS skip_note')
    FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory_log' AND INDEX_NAME = 'idx_restore_source');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `wms_inventory_log` ADD INDEX `idx_inv_log_dim`(`warehouse_id` ASC, `product_id` ASC, `batch_key` ASC, `id` ASC)',
        'SELECT ''SKIP：wms_inventory_log.idx_inv_log_dim 已存在'' AS skip_note')
    FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory_log' AND INDEX_NAME = 'idx_inv_log_dim');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ------------------------------------------------------------
-- 3) wms_stock_restore_action：原批次恢复动作凭证
--    action_key 取「来源类型:来源ID:来源明细ID:动作类型」由业务层拼，
--    同一动作重放时唯一键冲突即视为已恢复，不再二次回补库存
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `wms_stock_restore_action` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `action_key` varchar(160) COLLATE utf8mb4_bin NOT NULL COMMENT '业务恢复动作唯一键',
  `source_type` varchar(50) NOT NULL COMMENT '恢复来源单据类型：wms_outbound_order/sale_order',
  `source_id` bigint NOT NULL COMMENT '恢复来源单据ID',
  `source_no` varchar(50) NOT NULL COMMENT '恢复来源单据编号',
  `source_item_id` bigint NOT NULL COMMENT '恢复来源单据明细ID',
  `requested_qty` decimal(10, 2) NULL DEFAULT NULL COMMENT '请求恢复数量；NULL 表示恢复该明细全部剩余额度',
  `restored_qty` decimal(10, 2) NULL DEFAULT NULL COMMENT '实际恢复数量；NULL 表示未完成，0 表示确无出库可恢复',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE INDEX `uk_restore_action`(`action_key` ASC),
  INDEX `idx_restore_order`(`source_type` ASC, `source_id` ASC, `source_item_id` ASC)
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '原出库恢复动作凭证' ROW_FORMAT = DYNAMIC;

-- ------------------------------------------------------------
-- 4) 单据明细：收货采集批次与效期，出入库/盘点记录批次快照
-- ------------------------------------------------------------
SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `receiving_item` ADD COLUMN `batch_no` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT ''批次号，门店收货时填报，可空'' AFTER `unit`',
        'SELECT ''SKIP：receiving_item.batch_no 已存在'' AS skip_note')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'receiving_item' AND COLUMN_NAME = 'batch_no');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `receiving_item` ADD COLUMN `production_date` date NULL DEFAULT NULL COMMENT ''生产日期，有效期按商品保质期推算'' AFTER `batch_no`',
        'SELECT ''SKIP：receiving_item.production_date 已存在'' AS skip_note')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'receiving_item' AND COLUMN_NAME = 'production_date');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `receiving_item` ADD COLUMN `expiry_date` date NULL DEFAULT NULL COMMENT ''有效期至，未填时按生产日期+商品保质期推算'' AFTER `production_date`',
        'SELECT ''SKIP：receiving_item.expiry_date 已存在'' AS skip_note')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'receiving_item' AND COLUMN_NAME = 'expiry_date');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `wms_inbound_item` ADD COLUMN `batch_no` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT ''批次号快照'' AFTER `unit`',
        'SELECT ''SKIP：wms_inbound_item.batch_no 已存在'' AS skip_note')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inbound_item' AND COLUMN_NAME = 'batch_no');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `wms_inbound_item` ADD COLUMN `production_date` date NULL DEFAULT NULL COMMENT ''生产日期快照'' AFTER `batch_no`',
        'SELECT ''SKIP：wms_inbound_item.production_date 已存在'' AS skip_note')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inbound_item' AND COLUMN_NAME = 'production_date');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `wms_inbound_item` ADD COLUMN `expiry_date` date NULL DEFAULT NULL COMMENT ''有效期快照'' AFTER `production_date`',
        'SELECT ''SKIP：wms_inbound_item.expiry_date 已存在'' AS skip_note')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inbound_item' AND COLUMN_NAME = 'expiry_date');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `wms_outbound_item` ADD COLUMN `batch_no` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT ''批次号快照；跨批次出库时按批次拆行'' AFTER `unit`',
        'SELECT ''SKIP：wms_outbound_item.batch_no 已存在'' AS skip_note')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_outbound_item' AND COLUMN_NAME = 'batch_no');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `wms_outbound_item` ADD COLUMN `expiry_date` date NULL DEFAULT NULL COMMENT ''有效期快照'' AFTER `batch_no`',
        'SELECT ''SKIP：wms_outbound_item.expiry_date 已存在'' AS skip_note')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_outbound_item' AND COLUMN_NAME = 'expiry_date');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `wms_stocktake_item` ADD COLUMN `batch_no` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT ''批次号快照；批次盘点按行清点'' AFTER `unit`',
        'SELECT ''SKIP：wms_stocktake_item.batch_no 已存在'' AS skip_note')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_stocktake_item' AND COLUMN_NAME = 'batch_no');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `wms_stocktake_item` ADD COLUMN `expiry_date` date NULL DEFAULT NULL COMMENT ''有效期快照'' AFTER `batch_no`',
        'SELECT ''SKIP：wms_stocktake_item.expiry_date 已存在'' AS skip_note')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_stocktake_item' AND COLUMN_NAME = 'expiry_date');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ------------------------------------------------------------
-- 5) 主数据：商品保质期与仓库临期预警窗口
-- ------------------------------------------------------------
SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `product` ADD COLUMN `valid_days` int NULL DEFAULT NULL COMMENT ''保质期天数，为空表示不按批次管理效期'' AFTER `reference_price`',
        'SELECT ''SKIP：product.valid_days 已存在'' AS skip_note')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'product' AND COLUMN_NAME = 'valid_days');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `wms_warehouse` ADD COLUMN `expiry_warn_days` int NOT NULL DEFAULT 30 COMMENT ''临期预警提前天数，0 表示不预警'' AFTER `status`',
        'SELECT ''SKIP：wms_warehouse.expiry_warn_days 已存在'' AS skip_note')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_warehouse' AND COLUMN_NAME = 'expiry_warn_days');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 存量仓库由 ADD COLUMN 的 DEFAULT 30 直接补上，无需再 UPDATE

-- ------------------------------------------------------------
-- 6) 管理端菜单：临期预警页（排在全盘/调拨之后、库存流水之前）
-- ------------------------------------------------------------
UPDATE `sys_menu` SET deleted = 0, status = '0', update_time = NOW()
WHERE `menu_code` = 'wms' AND deleted = 1;

SET @wms_dir_id = (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'wms' AND `deleted` = 0 LIMIT 1);

SELECT IF(@wms_dir_id IS NULL,
          'SKIP：没有 deleted=0 的仓储目录，临期预警菜单未写入，补跑 2026-11-18-wms-inbound-inventory.sql 后重跑本节',
          CONCAT('OK：仓储目录 menu_id = ', @wms_dir_id)) AS step_6_parent_check;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @wms_dir_id, '临期预警', 'wms_expiry', 'menu', NULL, 'AlarmClock', '/wms/expiry', 'wms/expiry/index', 'wmsExpiry:view',
       6, '0', '0', '按批次有效期预警，先进先出提醒', NOW(), NOW(), 0
FROM DUAL WHERE @wms_dir_id IS NOT NULL;

UPDATE `sys_menu`
SET parent_id = IFNULL(@wms_dir_id, parent_id),
    menu_name = '临期预警', icon = 'AlarmClock', path = '/wms/expiry', component = 'wms/expiry/index',
    permission = 'wmsExpiry:view', sort_order = 6, visible = '0', status = '0',
    remark = '按批次有效期预警，先进先出提醒', deleted = 0, update_time = NOW()
WHERE `menu_code` = 'wms_expiry' AND @wms_dir_id IS NOT NULL;

-- 临期预警插在调拨单之后，库存流水顺延一位
UPDATE `sys_menu` SET sort_order = 7, update_time = NOW()
WHERE deleted = 0 AND `menu_code` = 'wms_inventory_log' AND sort_order < 7;

INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT r.id, m.id FROM `sys_role` r
JOIN `sys_menu` m ON m.deleted = 0 AND m.`menu_code` = 'wms_expiry'
WHERE r.id IN (1, 2);

-- ------------------------------------------------------------
-- 7) 存量出库流水回填恢复额度
--    只回填能一一对应的明细：同一单据同一商品有多行时不猜，留 NULL 由人工核实。
--    真实出库类型（7/10/11/12/15）才有额度；盘亏、调拨出、作废回滚不是该明细的出库，
--    不参与恢复，保持 NULL
-- ------------------------------------------------------------
UPDATE `wms_inventory_log` l
JOIN (
    SELECT oi.outbound_id AS source_id, oi.product_id, MIN(oi.id) AS source_item_id
    FROM `wms_outbound_item` oi
    WHERE oi.deleted = 0
    GROUP BY oi.outbound_id, oi.product_id
    HAVING COUNT(*) = 1
) m ON m.source_id = l.source_id AND m.product_id = l.product_id
SET l.source_item_id = m.source_item_id, l.restored_qty = 0
WHERE l.deleted = 0
  AND l.source_type = 'wms_outbound_order'
  AND l.change_type IN ('7', '10', '11', '12')
  AND l.change_qty < 0
  AND l.source_item_id IS NULL;

UPDATE `wms_inventory_log` l
JOIN (
    SELECT si.order_id AS source_id, si.product_id, MIN(si.id) AS source_item_id
    FROM `sale_order_item` si
    WHERE si.deleted = 0
    GROUP BY si.order_id, si.product_id
    HAVING COUNT(*) = 1
) m ON m.source_id = l.source_id AND m.product_id = l.product_id
SET l.source_item_id = m.source_item_id, l.restored_qty = 0
WHERE l.deleted = 0
  AND l.source_type = 'sale_order'
  AND l.change_type = '15'
  AND l.change_qty < 0
  AND l.source_item_id IS NULL;

-- ------------------------------------------------------------
-- 8) 落库结果自检
-- ------------------------------------------------------------
SELECT '库存可用量≠数量−占用的行数（应为 0）' AS item,
       (SELECT COUNT(*) FROM `wms_inventory`
         WHERE deleted = 0 AND `available_qty` <> `quantity` - `locked_qty`) AS cnt,
       IF((SELECT COUNT(*) FROM `wms_inventory`
            WHERE deleted = 0 AND `available_qty` <> `quantity` - `locked_qty`) = 0,
          'OK', '重跑第 1 节回填段')
UNION ALL
SELECT '分批次对账不平的仓库/商品/批次组合数（应为 0）',
       (SELECT COUNT(*) FROM (
            SELECT v.warehouse_id, v.product_id, v.batch_key,
                   v.quantity, IFNULL(SUM(l.change_qty), 0) AS log_sum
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
          'OK', '账实不平，先查 idx_inv_log_dim 维度上的流水')
UNION ALL
SELECT '已回填来源明细但恢复额度为空的流水（应为 0）',
       (SELECT COUNT(*) FROM `wms_inventory_log`
         WHERE deleted = 0 AND `source_item_id` IS NOT NULL AND `restored_qty` IS NULL),
       IF((SELECT COUNT(*) FROM `wms_inventory_log`
            WHERE deleted = 0 AND `source_item_id` IS NOT NULL AND `restored_qty` IS NULL) = 0,
          'OK', '第 7 节未覆盖，需手工核实')
UNION ALL
SELECT '额度未核实的出库流水（只提示，不阻断）',
       (SELECT COUNT(*) FROM `wms_inventory_log`
         WHERE deleted = 0 AND `change_qty` < 0
           AND `source_type` IN ('wms_outbound_order', 'sale_order')
           AND `change_type` IN ('7', '10', '11', '12', '15')
           AND `source_item_id` IS NULL),
       'INFO：同一单据同一商品有多行明细或明细已被删除，无法自动对应；相关作废只冲数量，不回原批次'
UNION ALL
SELECT 'wms_inventory 批次相关列数（应为 6：batch_no/available_qty/production_date/expiry_date/supplier_id/batch_key）',
       (SELECT COUNT(*) FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory'
           AND COLUMN_NAME IN ('batch_no', 'available_qty', 'production_date', 'expiry_date', 'supplier_id', 'batch_key')),
       IF((SELECT COUNT(*) FROM information_schema.COLUMNS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory'
              AND COLUMN_NAME IN ('batch_no', 'available_qty', 'production_date', 'expiry_date', 'supplier_id', 'batch_key')) = 6,
          'OK', '重跑第 1 节')
UNION ALL
SELECT 'wms_inventory_log 恢复相关列数（应为 6：source_item_id/restored_qty/original_log_id/restore_action_id/batch_no/batch_key）',
       (SELECT COUNT(*) FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory_log'
           AND COLUMN_NAME IN ('source_item_id', 'restored_qty', 'original_log_id', 'restore_action_id', 'batch_no', 'batch_key')),
       IF((SELECT COUNT(*) FROM information_schema.COLUMNS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory_log'
              AND COLUMN_NAME IN ('source_item_id', 'restored_qty', 'original_log_id', 'restore_action_id', 'batch_no', 'batch_key')) = 6,
          'OK', '重跑第 2 节')
UNION ALL
SELECT '恢复动作凭证表（应为 1）',
       (SELECT COUNT(*) FROM information_schema.TABLES
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_stock_restore_action'),
       IF((SELECT COUNT(*) FROM information_schema.TABLES
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_stock_restore_action') = 1,
          'OK', '重跑第 3 节')
UNION ALL
SELECT '临期预警菜单与角色授权（菜单 1 行 + 授权 2 行）',
       (SELECT CONCAT(
            (SELECT COUNT(*) FROM `sys_menu` WHERE deleted = 0 AND `menu_code` = 'wms_expiry'), ' + ',
            (SELECT COUNT(*) FROM `sys_role_menu` rm
               JOIN `sys_menu` m ON m.id = rm.menu_id AND m.deleted = 0
              WHERE rm.role_id IN (1, 2) AND m.`menu_code` = 'wms_expiry'))),
       IF((SELECT COUNT(*) FROM `sys_menu` WHERE deleted = 0 AND `menu_code` = 'wms_expiry') = 1
          AND (SELECT COUNT(*) FROM `sys_role_menu` rm
                 JOIN `sys_menu` m ON m.id = rm.menu_id AND m.deleted = 0
                WHERE rm.role_id IN (1, 2) AND m.`menu_code` = 'wms_expiry') = 2,
          'OK', '重跑第 6 节');

-- ------------------------------------------------------------
-- 9) 校验（执行后手工核对，注释状态）
-- ------------------------------------------------------------
-- 批次库存分布
-- SELECT warehouse_id, product_id, batch_no, expiry_date, quantity, available_qty
-- FROM wms_inventory WHERE deleted = 0 AND batch_no IS NOT NULL ORDER BY expiry_date IS NULL, expiry_date;
-- 临期与过期批次（数量 > 0）
-- SELECT warehouse_id, product_id, batch_no, expiry_date, quantity
-- FROM wms_inventory WHERE deleted = 0 AND quantity > 0 AND expiry_date IS NOT NULL
--  AND expiry_date <= DATE_ADD(CURDATE(), INTERVAL 30 DAY) ORDER BY expiry_date;
-- 可恢复额度剩余
-- SELECT l.id, l.source_type, l.source_id, l.source_item_id, l.batch_no,
--        ABS(l.change_qty) - IFNULL(l.restored_qty, 0) AS remain_qty
-- FROM wms_inventory_log l
-- WHERE l.deleted = 0 AND l.restored_qty IS NOT NULL AND ABS(l.change_qty) > l.restored_qty;
