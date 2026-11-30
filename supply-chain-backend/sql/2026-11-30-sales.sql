-- ============================================================
-- 八期：销售单据与销售出库成本快照
--   1) 4 张销售表：销售单 / 销售明细 / 销售退货单 / 销售退货明细
--   2) 库存流水变动类型补充 15-销售出库、16-销售退货入库（只改列注释，不加列）
--   3) 新增「销售管理」一级目录，销售单与销售退货两个页面及动作码
-- 脚本幂等：建表 IF NOT EXISTS，菜单按 menu_code 定位，不写死 sys_menu ID
--
-- 约定：
--   - 销售单提交即生效：同一事务里逐条扣减门店仓库存并写类型 15 流水，
--     出库时点的移动加权均价落到销售明细 cost_unit / cost_amount，作为毛利成本快照。
--   - 毛利按销售业务时间 sale_time 归期；流水 operate_time 取实际执行时间，
--     外部导入补记时两者可能跨期，差异即「跨期补记」，不强行回填流水时间。
--   - 门店端与总部都可手工登记，source_type 分别为 store / manual；外部系统本期不对接，
--     导入入口按 Excel 批量落库，外部单号仍作为幂等键保留。
--   - 退货写类型 16 入库流水，库存侧按当时均价入账；毛利侧冲减原销售明细成本。
--   - 作废只写类型 14 回滚并改单据状态，毛利报表按有效单据取数。
--   - 不造演示数据：销售必须经库存唯一写入口才能保证「库存行数量 = 流水累计」，
--     种子直接插销售单会破坏该不变量，演示单据请在界面上真跑。
--   - 本脚本与八期前端页面同批执行；页面未落地前单独跑菜单段会出现点开 404 的入口。
-- ============================================================

-- ------------------------------------------------------------
-- 0) 依赖自检：七期成本列、门店仓、角色先确认，缺项时后面的段会被跳过
-- ------------------------------------------------------------
SELECT dependency, status FROM (
    SELECT 1 AS ord, '七期成本列 wms_inventory_log.unit_cost / cost_amount' AS dependency,
           IF((SELECT COUNT(*) FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory_log'
                  AND COLUMN_NAME IN ('unit_cost', 'cost_amount')) = 2,
              'OK', 'MISSING：先执行 2026-11-29-wms-cost.sql') AS status
    UNION ALL
    SELECT 2, '门店仓 wms_warehouse 与库存表 wms_inventory',
           IF((SELECT COUNT(*) FROM information_schema.TABLES
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME IN ('wms_warehouse', 'wms_inventory')) = 2,
              'OK', 'MISSING：先执行 2026-11-18-wms-inbound-inventory.sql')
    UNION ALL
    SELECT 3, '角色 1 与 2（超级管理员 / 采购运营）',
           IF((SELECT COUNT(*) FROM sys_role WHERE id IN (1, 2) AND deleted = 0) = 2,
              'OK', 'MISSING：第 3 节的角色授权不会生效')
    UNION ALL
    SELECT 4, '销售目录是否被逻辑删除（menu_code = sales）',
           IF(EXISTS(SELECT 1 FROM sys_menu WHERE deleted = 1 AND menu_code = 'sales'),
              'EXISTS：uk_menu_code 会吞掉重建，第 3 节已就地复活', '无')
) d ORDER BY ord;

-- ------------------------------------------------------------
-- 1) 表结构
--    金额 2 位、单价 4 位、数量 2 位，与库存和成本落账精度一致
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sale_order` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '销售单ID',
  `sale_no` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '销售单号，前缀 SO',
  `store_id` bigint NOT NULL COMMENT '门店ID',
  `warehouse_id` bigint NOT NULL COMMENT '出库门店仓ID（由门店带出，冗余便于流水回查）',
  `sale_time` datetime NOT NULL COMMENT '销售业务时间，毛利按此归期',
  `source_type` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL DEFAULT 'manual' COMMENT '来源：manual-总部代登记 store-门店登记 import-外部导入',
  `external_no` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '外部单号，导入幂等键；手工登记为空',
  `status` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL DEFAULT '0' COMMENT '状态：0-生效 1-已作废',
  `total_qty` decimal(10, 2) NOT NULL DEFAULT 0.00 COMMENT '销售数量合计（商品单位不统一，仅作账面登记）',
  `gross_amount` decimal(14, 2) NOT NULL DEFAULT 0.00 COMMENT '销售金额（折前）',
  `discount_amount` decimal(14, 2) NOT NULL DEFAULT 0.00 COMMENT '折扣合计',
  `net_amount` decimal(14, 2) NOT NULL DEFAULT 0.00 COMMENT '净销售额 = 折前金额 − 折扣',
  `total_cost_amount` decimal(14, 2) NOT NULL DEFAULT 0.00 COMMENT '销售成本合计（出库时点移动加权均价快照）',
  `operator_id` bigint NULL DEFAULT NULL COMMENT '登记人ID',
  `operator_name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '登记人名称',
  `void_time` datetime NULL DEFAULT NULL COMMENT '作废时间',
  `void_id` bigint NULL DEFAULT NULL COMMENT '作废人ID',
  `void_name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '作废人名称',
  `void_reason` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '作废原因',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '备注',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_sale_no`(`sale_no` ASC, (IF(`deleted` = 0, 0, NULL))) USING BTREE,
  UNIQUE INDEX `uk_sale_external`(`store_id` ASC, `external_no` ASC, (IF(`deleted` = 0, 0, NULL))) USING BTREE,
  INDEX `idx_store_time`(`store_id` ASC, `deleted` ASC, `sale_time` ASC) USING BTREE,
  INDEX `idx_status_time`(`status` ASC, `sale_time` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '销售单表' ROW_FORMAT = DYNAMIC;

CREATE TABLE IF NOT EXISTS `sale_order_item` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '销售明细ID',
  `order_id` bigint NOT NULL COMMENT '销售单ID',
  `product_id` bigint NOT NULL COMMENT '商品ID',
  `product_code` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '商品编码快照',
  `product_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '商品名称快照',
  `specification` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '规格快照',
  `unit` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '单位快照',
  `qty` decimal(10, 2) NOT NULL DEFAULT 0.00 COMMENT '销售数量',
  `sale_price` decimal(12, 4) NOT NULL DEFAULT 0.0000 COMMENT '成交单价（含折前）',
  `gross_amount` decimal(14, 2) NOT NULL DEFAULT 0.00 COMMENT '折前金额 = 数量 × 成交单价',
  `discount_amount` decimal(14, 2) NOT NULL DEFAULT 0.00 COMMENT '行折扣（整单折扣按比例分摊后落行）',
  `net_amount` decimal(14, 2) NOT NULL DEFAULT 0.00 COMMENT '行净销售额',
  `cost_unit` decimal(10, 4) NOT NULL DEFAULT 0.0000 COMMENT '销售成本单价：出库前移动加权均价快照',
  `cost_amount` decimal(14, 2) NOT NULL DEFAULT 0.00 COMMENT '销售成本金额 = 数量 × 成本单价',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '备注',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_order`(`order_id` ASC) USING BTREE,
  INDEX `idx_product`(`product_id` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '销售单明细表' ROW_FORMAT = DYNAMIC;

CREATE TABLE IF NOT EXISTS `sale_return_order` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '销售退货单ID',
  `return_no` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '退货单号，前缀 SR',
  `store_id` bigint NOT NULL COMMENT '门店ID',
  `sale_order_id` bigint NOT NULL COMMENT '原销售单ID',
  `return_time` datetime NOT NULL COMMENT '退货业务时间，毛利按此归期',
  `status` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL DEFAULT '0' COMMENT '状态：0-生效 1-已作废',
  `total_qty` decimal(10, 2) NOT NULL DEFAULT 0.00 COMMENT '退货数量合计',
  `refund_amount` decimal(14, 2) NOT NULL DEFAULT 0.00 COMMENT '退款金额（按原行净额单价）',
  `total_cost_amount` decimal(14, 2) NOT NULL DEFAULT 0.00 COMMENT '退货成本合计（取原销售明细成本）',
  `reason` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '退货原因',
  `operator_id` bigint NULL DEFAULT NULL COMMENT '登记人ID',
  `operator_name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '登记人名称',
  `void_time` datetime NULL DEFAULT NULL COMMENT '作废时间',
  `void_id` bigint NULL DEFAULT NULL COMMENT '作废人ID',
  `void_name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '作废人名称',
  `void_reason` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '作废原因',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '备注',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_return_no`(`return_no` ASC, (IF(`deleted` = 0, 0, NULL))) USING BTREE,
  INDEX `idx_sale_order`(`sale_order_id` ASC) USING BTREE,
  INDEX `idx_store_time`(`store_id` ASC, `deleted` ASC, `return_time` ASC) USING BTREE,
  INDEX `idx_status_time`(`status` ASC, `return_time` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '销售退货单表' ROW_FORMAT = DYNAMIC;

CREATE TABLE IF NOT EXISTS `sale_return_item` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '销售退货明细ID',
  `return_order_id` bigint NOT NULL COMMENT '退货单ID',
  `sale_item_id` bigint NOT NULL COMMENT '原销售明细ID（累计退量校验与成本冲减依据）',
  `product_id` bigint NOT NULL COMMENT '商品ID',
  `product_code` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '商品编码快照',
  `product_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '商品名称快照',
  `specification` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '规格快照',
  `unit` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '单位快照',
  `qty` decimal(10, 2) NOT NULL DEFAULT 0.00 COMMENT '退货数量',
  `refund_price` decimal(12, 4) NOT NULL DEFAULT 0.0000 COMMENT '退款单价，取原销售明细净额单价',
  `refund_amount` decimal(14, 2) NOT NULL DEFAULT 0.00 COMMENT '退款金额',
  `cost_unit` decimal(10, 4) NOT NULL DEFAULT 0.0000 COMMENT '冲减成本单价，取原销售明细成本单价',
  `cost_amount` decimal(14, 2) NOT NULL DEFAULT 0.00 COMMENT '冲减成本金额',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '备注',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_return_order`(`return_order_id` ASC) USING BTREE,
  INDEX `idx_sale_item`(`sale_item_id` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '销售退货明细表' ROW_FORMAT = DYNAMIC;

-- ------------------------------------------------------------
-- 2) 流水类型注释：补 15 / 16，方向按流水符号判，报表聚合不用改
-- ------------------------------------------------------------
SET @ddl = IF(
  (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory_log'
      AND COLUMN_NAME = 'change_type') = 1,
  'ALTER TABLE `wms_inventory_log` MODIFY COLUMN `change_type` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL DEFAULT '''' '
    'COMMENT ''变动类型: 1-采购入库 2-期初入库 3-盘盈入库 4-调拨入库 5-其他入库 6-退货入库 7-报损出库 8-盘亏出库 9-调拨出库 10-退供出库 11-领用出库 12-其他出库 13-入库作废回滚 14-出库作废回滚 15-销售出库 16-销售退货入库''',
  'SELECT ''SKIP：缺少 wms_inventory_log.change_type'' AS step_2_comment');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ------------------------------------------------------------
-- 3) 菜单与授权：销售管理目录（一级）+ 销售单 / 销售退货 + 动作码
--    一级菜单顺延：采购 1、销售 2、基础 3、报表 4、仓储 5、系统 6
-- ------------------------------------------------------------
UPDATE `sys_menu` SET deleted = 0, status = '0', update_time = NOW()
WHERE `menu_code` = 'sales' AND deleted = 1;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT 0, '销售管理', 'sales', 'directory', NULL, 'ShoppingCart', '/sales', '', NULL, 2, '0', '0',
       '门店销售单、销售退货与毛利分析', NOW(), NOW(), 0;

UPDATE `sys_menu`
SET parent_id = 0, menu_name = '销售管理', menu_type = 'directory', icon = 'ShoppingCart', path = '/sales',
    component = '', permission = NULL, sort_order = 2, visible = '0', status = '0',
    remark = '门店销售单、销售退货与毛利分析', deleted = 0, update_time = NOW()
WHERE `menu_code` = 'sales';

-- 原有目录整体后移一位，销售紧跟采购
UPDATE `sys_menu` SET sort_order = 3, update_time = NOW() WHERE `menu_code` = 'basic' AND deleted = 0;
UPDATE `sys_menu` SET sort_order = 4, update_time = NOW() WHERE `menu_code` = 'report' AND deleted = 0;
UPDATE `sys_menu` SET sort_order = 5, update_time = NOW() WHERE `menu_code` = 'wms' AND deleted = 0;
UPDATE `sys_menu` SET sort_order = 6, update_time = NOW() WHERE `menu_code` = 'system' AND deleted = 0;

SET @sales_dir_id = (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'sales' AND `deleted` = 0 LIMIT 1);
SELECT IF(@sales_dir_id IS NULL,
          'SKIP：销售目录未写入，检查 uk_menu_code 冲突',
          CONCAT('OK：销售目录 menu_id = ', @sales_dir_id)) AS step_3_dir_check;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @sales_dir_id, '销售单', 'sale_order', 'menu', NULL, 'SoldOut', '/sales/order', 'sales/order/index', 'saleOrder:view',
       1, '0', '0', '门店销售登记、导入与作废', NOW(), NOW(), 0
FROM DUAL WHERE @sales_dir_id IS NOT NULL;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @sales_dir_id, '销售退货', 'sale_return', 'menu', NULL, 'RefreshLeft', '/sales/return', 'sales/return/index', 'saleReturn:view',
       2, '0', '0', '按原销售明细退货并冲减毛利', NOW(), NOW(), 0
FROM DUAL WHERE @sales_dir_id IS NOT NULL;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @sales_dir_id, '毛利分析', 'sale_report', 'menu', NULL, 'TrendCharts', '/sales/report', 'sales/report/index', 'saleReport:view',
       3, '0', '0', '按门店与商品汇总销售额、成本与毛利', NOW(), NOW(), 0
FROM DUAL WHERE @sales_dir_id IS NOT NULL;

UPDATE `sys_menu`
SET parent_id = IFNULL(@sales_dir_id, parent_id), menu_name = '销售单', icon = 'SoldOut', path = '/sales/order',
    component = 'sales/order/index', permission = 'saleOrder:view', sort_order = 1, visible = '0', status = '0',
    remark = '门店销售登记、导入与作废', deleted = 0, update_time = NOW()
WHERE `menu_code` = 'sale_order' AND @sales_dir_id IS NOT NULL;

UPDATE `sys_menu`
SET parent_id = IFNULL(@sales_dir_id, parent_id), menu_name = '销售退货', icon = 'RefreshLeft', path = '/sales/return',
    component = 'sales/return/index', permission = 'saleReturn:view', sort_order = 2, visible = '0', status = '0',
    remark = '按原销售明细退货并冲减毛利', deleted = 0, update_time = NOW()
WHERE `menu_code` = 'sale_return' AND @sales_dir_id IS NOT NULL;

UPDATE `sys_menu`
SET parent_id = IFNULL(@sales_dir_id, parent_id), menu_name = '毛利分析', icon = 'TrendCharts', path = '/sales/report',
    component = 'sales/report/index', permission = 'saleReport:view', sort_order = 3, visible = '0', status = '0',
    remark = '按门店与商品汇总销售额、成本与毛利', deleted = 0, update_time = NOW()
WHERE `menu_code` = 'sale_report' AND @sales_dir_id IS NOT NULL;

UPDATE `sys_menu` SET deleted = 0, update_time = NOW()
WHERE `menu_code` IN ('sale_order_create', 'sale_order_import', 'sale_order_cancel',
                      'sale_return_create', 'sale_return_cancel') AND deleted = 1;

SET @sale_order_id = (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'sale_order' AND `deleted` = 0 LIMIT 1);
SET @sale_return_id = (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'sale_return' AND `deleted` = 0 LIMIT 1);

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @sale_order_id, '登记销售单', 'sale_order_create', 'button', NULL, NULL, NULL, NULL, 'saleOrder:create',
       1, '1', '0', '销售单-手工登记并扣减库存', NOW(), NOW(), 0
FROM DUAL WHERE @sale_order_id IS NOT NULL;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @sale_order_id, '导入销售单', 'sale_order_import', 'button', NULL, NULL, NULL, NULL, 'saleOrder:import',
       2, '1', '0', '销售单-外部销售数据批量导入', NOW(), NOW(), 0
FROM DUAL WHERE @sale_order_id IS NOT NULL;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @sale_order_id, '作废销售单', 'sale_order_cancel', 'button', NULL, NULL, NULL, NULL, 'saleOrder:cancel',
       3, '1', '0', '销售单-作废并回滚库存（仅限当期或次日）', NOW(), NOW(), 0
FROM DUAL WHERE @sale_order_id IS NOT NULL;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @sale_return_id, '登记销售退货', 'sale_return_create', 'button', NULL, NULL, NULL, NULL, 'saleReturn:create',
       1, '1', '0', '销售退货-按原销售明细登记退货', NOW(), NOW(), 0
FROM DUAL WHERE @sale_return_id IS NOT NULL;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @sale_return_id, '作废销售退货', 'sale_return_cancel', 'button', NULL, NULL, NULL, NULL, 'saleReturn:cancel',
       2, '1', '0', '销售退货-作废并回滚入库', NOW(), NOW(), 0
FROM DUAL WHERE @sale_return_id IS NOT NULL;

-- 只补超级管理员与采购运营，门店/供应商角色不进入管理端销售页
INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT r.id, m.id FROM `sys_role` r
JOIN `sys_menu` m ON m.deleted = 0
    AND m.`menu_code` IN ('sales', 'sale_order', 'sale_order_create', 'sale_order_import', 'sale_order_cancel',
                          'sale_return', 'sale_return_create', 'sale_return_cancel', 'sale_report')
WHERE r.id IN (1, 2);

-- ------------------------------------------------------------
-- 4) 落库结果自检
-- ------------------------------------------------------------
SELECT '销售表数量（应为 4）' AS item,
       (SELECT COUNT(*) FROM information_schema.TABLES
         WHERE TABLE_SCHEMA = DATABASE()
           AND TABLE_NAME IN ('sale_order', 'sale_order_item', 'sale_return_order', 'sale_return_item')) AS cnt,
       IF((SELECT COUNT(*) FROM information_schema.TABLES
            WHERE TABLE_SCHEMA = DATABASE()
              AND TABLE_NAME IN ('sale_order', 'sale_order_item', 'sale_return_order', 'sale_return_item')) = 4,
          'OK', '重跑第 1 节') AS status
UNION ALL
SELECT '流水类型注释含 15/16',
       (SELECT COUNT(*) FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory_log'
           AND COLUMN_NAME = 'change_type'
           AND COLUMN_COMMENT LIKE '%15-销售出库%' AND COLUMN_COMMENT LIKE '%16-销售退货入库%'),
       IF((SELECT COUNT(*) FROM information_schema.COLUMNS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory_log'
              AND COLUMN_NAME = 'change_type'
              AND COLUMN_COMMENT LIKE '%15-销售出库%' AND COLUMN_COMMENT LIKE '%16-销售退货入库%') = 1,
          'OK', '重跑第 2 节')
UNION ALL
SELECT '销售菜单行数（应为 9）',
       (SELECT COUNT(*) FROM `sys_menu`
         WHERE deleted = 0 AND `menu_code` IN ('sales', 'sale_order', 'sale_order_create', 'sale_order_import',
                                               'sale_order_cancel', 'sale_return', 'sale_return_create', 'sale_return_cancel',
                                               'sale_report')),
       IF((SELECT COUNT(*) FROM `sys_menu`
            WHERE deleted = 0 AND `menu_code` IN ('sales', 'sale_order', 'sale_order_create', 'sale_order_import',
                                                  'sale_order_cancel', 'sale_return', 'sale_return_create', 'sale_return_cancel',
                                                  'sale_report')) = 9,
          'OK', '重跑第 3 节')
UNION ALL
SELECT '角色 1/2 的销售菜单授权行数（应为 18）',
       (SELECT COUNT(*) FROM `sys_role_menu` rm
         JOIN `sys_menu` m ON m.id = rm.menu_id AND m.deleted = 0
         WHERE rm.role_id IN (1, 2)
           AND m.`menu_code` IN ('sales', 'sale_order', 'sale_order_create', 'sale_order_import', 'sale_order_cancel',
                                 'sale_return', 'sale_return_create', 'sale_return_cancel', 'sale_report')),
       IF((SELECT COUNT(*) FROM `sys_role_menu` rm
            JOIN `sys_menu` m ON m.id = rm.menu_id AND m.deleted = 0
            WHERE rm.role_id IN (1, 2)
              AND m.`menu_code` IN ('sales', 'sale_order', 'sale_order_create', 'sale_order_import', 'sale_order_cancel',
                                    'sale_return', 'sale_return_create', 'sale_return_cancel', 'sale_report')) = 18,
          'OK', '重跑第 3 节授权段')
UNION ALL
SELECT '一级菜单排序（采购/销售/基础/报表/仓储/系统）',
       (SELECT GROUP_CONCAT(CONCAT(`menu_code`, '=', `sort_order`) ORDER BY `sort_order`)
          FROM `sys_menu`
         WHERE deleted = 0 AND `menu_code` IN ('purchase', 'sales', 'basic', 'report', 'wms', 'system')),
       '仅供核对，顺序应为 purchase=1 sales=2 basic=3 report=4 wms=5 system=6';

-- 菜单落库结果：应看到 销售目录 + 3 个页面 + 5 个按钮，granted_roles 至少含 1 与 2
SELECT m.menu_code, m.id AS menu_id, m.parent_id, m.menu_type, m.permission,
       (SELECT GROUP_CONCAT(r.id ORDER BY r.id) FROM `sys_role_menu` rm
         JOIN `sys_role` r ON r.id = rm.role_id WHERE rm.menu_id = m.id) AS granted_roles
FROM `sys_menu` m
WHERE m.deleted = 0
  AND m.menu_code IN ('sales', 'sale_order', 'sale_order_create', 'sale_order_import', 'sale_order_cancel',
                      'sale_return', 'sale_return_create', 'sale_return_cancel', 'sale_report')
ORDER BY m.menu_type DESC, m.sort_order;
