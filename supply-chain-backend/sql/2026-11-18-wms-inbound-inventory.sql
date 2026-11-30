-- ============================================================
-- 门店仓储（WMS）一期：门店仓 + 库存 + 收货自动入库 + 库存流水
-- 日期：2026-11-18    分支：wms-dev
--
-- 执行方式（脚本可重复执行）：
--   mysql -uroot -p supply_chain < 2026-11-18-wms-inbound-inventory.sql
--
-- 内容：
--   1) 5 张 wms_ 表：仓库、库存、入库单、入库明细、库存流水
--   2) 为存量门店补建门店仓
--   3) 期初回补：把已结案收货（status 1-已收货 / 2-部分收货）的
--      「实收 - 破损」按门店+商品汇总成期初入库单、库存行与流水
--   4) 管理端「仓储管理」菜单与 wms* 动作码授权
--
-- 约定：
--   - 出库单、盘点单、调拨单不在本期，表到对应阶段再建；
--     wms_inventory.locked_qty / unit_cost 先建列，本期恒为 0。
--   - 唯一索引沿用本仓既有写法 (IF(deleted = 0, 0, NULL))，逻辑删除后不占用编码。
--   - 异常未结案（status 3-异常）的收货不回补库存。
-- ============================================================

-- ------------------------------------------------------------
-- 1) 表结构
-- ------------------------------------------------------------

CREATE TABLE IF NOT EXISTS `wms_warehouse` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '仓库ID',
  `warehouse_code` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '仓库编码',
  `warehouse_name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '仓库名称',
  `warehouse_type` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL DEFAULT '0' COMMENT '仓库类型: 0-门店仓 1-总仓(预留)',
  `store_id` bigint NULL DEFAULT NULL COMMENT '归属门店ID（门店仓必填）',
  `address` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '地址',
  `contact_name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '联系人',
  `contact_phone` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '联系电话',
  `status` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '0' COMMENT '状态: 0-启用 1-停用',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '备注',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_warehouse_code`(`warehouse_code` ASC, (IF(`deleted` = 0, 0, NULL))) USING BTREE,
  UNIQUE INDEX `uk_warehouse_store`(`store_id` ASC, (IF(`deleted` = 0, 0, NULL))) USING BTREE,
  INDEX `idx_store`(`store_id` ASC) USING BTREE,
  INDEX `idx_status`(`status` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '仓库表（门店仓）' ROW_FORMAT = DYNAMIC;

CREATE TABLE IF NOT EXISTS `wms_inventory` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '库存ID',
  `warehouse_id` bigint NOT NULL COMMENT '仓库ID',
  `store_id` bigint NOT NULL COMMENT '门店ID（冗余，便于门店端免联表查询）',
  `product_id` bigint NOT NULL COMMENT '商品ID',
  `product_code` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '商品编码',
  `product_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '商品名称',
  `specification` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '规格',
  `unit` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '单位',
  `quantity` decimal(10, 2) NOT NULL DEFAULT 0.00 COMMENT '库存数量',
  `locked_qty` decimal(10, 2) NOT NULL DEFAULT 0.00 COMMENT '占用数量（调拨/待出库占用，本期恒为0）',
  `unit_cost` decimal(10, 4) NOT NULL DEFAULT 0.0000 COMMENT '库存单位成本（本期不落账）',
  `version` int NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '备注',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_inventory`(`warehouse_id` ASC, `product_id` ASC, (IF(`deleted` = 0, 0, NULL))) USING BTREE,
  INDEX `idx_store_product`(`store_id` ASC, `product_id` ASC) USING BTREE,
  INDEX `idx_product`(`product_id` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '库存表' ROW_FORMAT = DYNAMIC;

CREATE TABLE IF NOT EXISTS `wms_inbound_order` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '入库单ID',
  `inbound_no` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '入库单号',
  `warehouse_id` bigint NOT NULL COMMENT '仓库ID',
  `store_id` bigint NOT NULL COMMENT '门店ID',
  `inbound_type` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL DEFAULT '1' COMMENT '入库类型: 1-采购入库 2-退货入库 3-盘盈入库 4-调拨入库 5-期初入库 6-其他入库',
  `source_type` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL DEFAULT '' COMMENT '来源单据类型: receiving_record/init/manual',
  `source_id` bigint NULL DEFAULT NULL COMMENT '来源单据ID（人工入库为空）',
  `source_no` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '来源单据编号',
  `order_id` bigint NULL DEFAULT NULL COMMENT '采购单ID',
  `supplier_id` bigint NULL DEFAULT NULL COMMENT '供应商ID',
  `supplier_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '供应商名称',
  `total_qty` decimal(10, 2) NOT NULL DEFAULT 0.00 COMMENT '入库数量合计（商品单位不统一，仅作账面登记，不可跨行展示）',
  `total_amount` decimal(12, 2) NOT NULL DEFAULT 0.00 COMMENT '入库总金额',
  `inbound_time` datetime NULL DEFAULT NULL COMMENT '入库时间',
  `status` varchar(32) NOT NULL DEFAULT '2' COMMENT '状态: 2-已入库 3-已作废',
  `operator_id` bigint NULL DEFAULT NULL COMMENT '操作人ID',
  `operator_name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '操作人名称',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '备注',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_inbound_no`(`inbound_no` ASC, (IF(`deleted` = 0, 0, NULL))) USING BTREE,
  UNIQUE INDEX `uk_inbound_source`(`source_type` ASC, `source_id` ASC, (IF(`deleted` = 0, 0, NULL))) USING BTREE,
  INDEX `idx_store_time`(`store_id` ASC, `deleted` ASC, `inbound_time` ASC) USING BTREE,
  INDEX `idx_warehouse`(`warehouse_id` ASC) USING BTREE,
  INDEX `idx_order`(`order_id` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '入库单表' ROW_FORMAT = DYNAMIC;

CREATE TABLE IF NOT EXISTS `wms_inbound_item` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '入库明细ID',
  `inbound_id` bigint NOT NULL COMMENT '入库单ID',
  `receiving_item_id` bigint NULL DEFAULT NULL COMMENT '收货明细ID',
  `order_item_id` bigint NULL DEFAULT NULL COMMENT '采购单明细ID',
  `product_id` bigint NOT NULL COMMENT '商品ID',
  `product_code` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '商品编码',
  `product_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '商品名称',
  `specification` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '规格',
  `unit` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '单位',
  `expected_qty` decimal(10, 2) NULL DEFAULT 0.00 COMMENT '应收数量（采购数量）',
  `received_qty` decimal(10, 2) NULL DEFAULT 0.00 COMMENT '实收数量',
  `qualified_qty` decimal(10, 2) NOT NULL DEFAULT 0.00 COMMENT '合格入库数量（实收-破损）',
  `damaged_qty` decimal(10, 2) NOT NULL DEFAULT 0.00 COMMENT '破损数量（不计入库存）',
  `shortage_qty` decimal(10, 2) NOT NULL DEFAULT 0.00 COMMENT '缺货数量',
  `unit_price` decimal(10, 2) NULL DEFAULT NULL COMMENT '采购单价',
  `amount` decimal(12, 2) NULL DEFAULT 0.00 COMMENT '入库金额（合格数量*单价）',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '备注',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_inbound`(`inbound_id` ASC) USING BTREE,
  INDEX `idx_product`(`product_id` ASC) USING BTREE,
  INDEX `idx_order_item`(`order_item_id` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '入库单明细表' ROW_FORMAT = DYNAMIC;

CREATE TABLE IF NOT EXISTS `wms_inventory_log` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '流水ID',
  `warehouse_id` bigint NOT NULL COMMENT '仓库ID',
  `store_id` bigint NOT NULL COMMENT '门店ID',
  `product_id` bigint NOT NULL COMMENT '商品ID',
  `product_code` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '商品编码',
  `product_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '商品名称',
  `unit` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '单位',
  `change_type` varchar(32) NOT NULL DEFAULT '' COMMENT '变动类型: 1-采购入库 2-期初入库 3-盘盈入库 4-调拨入库 5-其他入库 6-退货入库 7-报损出库 8-盘亏出库 9-调拨出库 10-退供出库 11-领用出库 12-其他出库 13-入库作废回滚',
  `change_qty` decimal(10, 2) NOT NULL DEFAULT 0.00 COMMENT '变动数量（正数入库，负数出库）',
  `before_qty` decimal(10, 2) NOT NULL DEFAULT 0.00 COMMENT '变动前数量',
  `after_qty` decimal(10, 2) NOT NULL DEFAULT 0.00 COMMENT '变动后数量',
  `source_type` varchar(50) NOT NULL DEFAULT '' COMMENT '来源单据类型: wms_inbound_order-入库单 init-期初回补入库单',
  `source_id` bigint NULL DEFAULT NULL COMMENT '来源单据ID',
  `source_no` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '来源单据编号',
  `operator_id` bigint NULL DEFAULT NULL COMMENT '操作人ID',
  `operator_name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '操作人名称',
  `operate_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '操作时间',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '备注',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_product_time`(`warehouse_id` ASC, `product_id` ASC, `operate_time` ASC) USING BTREE,
  INDEX `idx_store_time`(`store_id` ASC, `deleted` ASC, `operate_time` ASC) USING BTREE,
  INDEX `idx_source`(`source_type` ASC, `source_id` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '库存流水表' ROW_FORMAT = DYNAMIC;

-- ------------------------------------------------------------
-- 2) 存量门店补建门店仓（编码 SW+门店编码；已有仓的门店跳过）
-- ------------------------------------------------------------
INSERT INTO `wms_warehouse`
    (`warehouse_code`, `warehouse_name`, `warehouse_type`, `store_id`, `address`,
     `contact_name`, `contact_phone`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT CONCAT('SW', s.store_code), CONCAT(s.store_name, '门店仓'), '0', s.id, IFNULL(s.address, ''),
       IFNULL(s.contact_name, ''), IFNULL(s.contact_phone, ''), s.status, '门店收货自动入库的目标仓库', NOW(), NOW(), 0
FROM `store` s
WHERE s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM `wms_warehouse` w WHERE w.deleted = 0 AND w.store_id = s.id);

-- ------------------------------------------------------------
-- 3) 期初回补
--    3.1 入库单：一条已结案收货记录对应一张期初入库单
--    回补只处理上线前的历史收货；收货确认已自动生成入库单的记录必须排除，
--    否则同一批收货会再进一次流水而库存行不再增加，账实对不上
-- ------------------------------------------------------------
INSERT INTO `wms_inbound_order`
    (`inbound_no`, `warehouse_id`, `store_id`, `inbound_type`, `source_type`, `source_id`, `source_no`,
     `order_id`, `supplier_id`, `supplier_name`, `total_qty`, `total_amount`, `inbound_time`, `status`,
     `operator_id`, `operator_name`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT CONCAT('INIT', LPAD(r.id, 12, '0')), w.id, r.store_id, '5', 'init', r.id, o.order_no,
       r.order_id, o.supplier_id, IFNULL(o.supplier_name, ''),
       (SELECT IFNULL(SUM(GREATEST(IFNULL(i.actual_quantity, 0) - IFNULL(i.damaged_quantity, 0), 0)), 0)
        FROM `receiving_item` i WHERE i.deleted = 0 AND i.receiving_id = r.id),
       (SELECT IFNULL(SUM(GREATEST(IFNULL(i.actual_quantity, 0) - IFNULL(i.damaged_quantity, 0), 0)
                                    * IFNULL(oi.unit_price, 0)), 0)
        FROM `receiving_item` i
        LEFT JOIN `purchase_order_item` oi ON oi.id = i.order_item_id AND oi.deleted = 0
        WHERE i.deleted = 0 AND i.receiving_id = r.id),
       IFNULL(r.receiving_time, r.create_time), '2',
       r.operator_id, IFNULL(r.operator_name, '系统回补'), '历史收货期初回补', NOW(), NOW(), 0
FROM `receiving_record` r
JOIN `wms_warehouse` w ON w.deleted = 0 AND w.store_id = r.store_id
LEFT JOIN `purchase_order` o ON o.id = r.order_id AND o.deleted = 0
WHERE r.deleted = 0
  AND r.status IN ('1', '2')
  AND IFNULL(r.abnormal_placeholder, 0) = 0
  AND NOT EXISTS (SELECT 1 FROM `wms_inbound_order` b
                  WHERE b.deleted = 0 AND b.source_type = 'init' AND b.source_id = r.id)
  AND NOT EXISTS (SELECT 1 FROM `wms_inbound_order` b
                  WHERE b.deleted = 0 AND b.source_type = 'receiving_record' AND b.source_id = r.id);

--    3.2 入库明细：按收货明细逐行落，破损只记数量不进库存
INSERT INTO `wms_inbound_item`
    (`inbound_id`, `receiving_item_id`, `order_item_id`, `product_id`, `product_code`, `product_name`,
     `specification`, `unit`, `expected_qty`, `received_qty`, `qualified_qty`, `damaged_qty`,
     `shortage_qty`, `unit_price`, `amount`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT b.id, i.id, i.order_item_id, i.product_id, IFNULL(i.product_code, ''), IFNULL(i.product_name, ''),
       IFNULL(i.specification, ''), IFNULL(i.unit, ''), IFNULL(i.ordered_quantity, 0),
       IFNULL(i.actual_quantity, 0),
       GREATEST(IFNULL(i.actual_quantity, 0) - IFNULL(i.damaged_quantity, 0), 0),
       IFNULL(i.damaged_quantity, 0), IFNULL(i.shortage_quantity, 0),
       oi.unit_price,
       GREATEST(IFNULL(i.actual_quantity, 0) - IFNULL(i.damaged_quantity, 0), 0) * IFNULL(oi.unit_price, 0),
       IFNULL(i.remark, ''), NOW(), NOW(), 0
FROM `receiving_item` i
JOIN `receiving_record` r ON r.id = i.receiving_id AND r.deleted = 0
JOIN `wms_inbound_order` b ON b.deleted = 0 AND b.source_type = 'init' AND b.source_id = r.id
LEFT JOIN `purchase_order_item` oi ON oi.id = i.order_item_id AND oi.deleted = 0
WHERE i.deleted = 0
  AND r.status IN ('1', '2')
  AND IFNULL(r.abnormal_placeholder, 0) = 0
  AND GREATEST(IFNULL(i.actual_quantity, 0) - IFNULL(i.damaged_quantity, 0), 0) > 0
  AND NOT EXISTS (SELECT 1 FROM `wms_inbound_item` x
                  WHERE x.deleted = 0 AND x.inbound_id = b.id AND x.receiving_item_id = i.id);

--    3.3 库存行：只给从未产生过流水的（仓库+商品）建期初行
INSERT INTO `wms_inventory`
    (`warehouse_id`, `store_id`, `product_id`, `product_code`, `product_name`, `specification`, `unit`,
     `quantity`, `locked_qty`, `unit_cost`, `version`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT s.warehouse_id, s.store_id, s.product_id, s.product_code, s.product_name, s.specification, s.unit,
       s.qty, 0.00, 0.0000, 0, '期初回补', NOW(), NOW(), 0
FROM (
    SELECT b.warehouse_id, b.store_id, i.product_id,
           MAX(i.product_code) AS product_code, MAX(i.product_name) AS product_name,
           MAX(i.specification) AS specification, MAX(i.unit) AS unit,
           SUM(i.qualified_qty) AS qty
    FROM `wms_inbound_order` b
    JOIN `wms_inbound_item` i ON i.deleted = 0 AND i.inbound_id = b.id
    WHERE b.deleted = 0 AND b.source_type = 'init' AND b.status = '2'
    GROUP BY b.warehouse_id, b.store_id, i.product_id
) s
WHERE NOT EXISTS (SELECT 1 FROM `wms_inventory` v
                  WHERE v.deleted = 0 AND v.warehouse_id = s.warehouse_id AND v.product_id = s.product_id)
  AND NOT EXISTS (SELECT 1 FROM `wms_inventory_log` l
                  WHERE l.deleted = 0 AND l.warehouse_id = s.warehouse_id AND l.product_id = s.product_id);

--    3.4 流水：期初入库按单逐笔落，before/after 按同商品期初单号累计
INSERT INTO `wms_inventory_log`
    (`warehouse_id`, `store_id`, `product_id`, `product_code`, `product_name`, `unit`,
     `change_type`, `change_qty`, `before_qty`, `after_qty`, `source_type`, `source_id`, `source_no`,
     `operator_id`, `operator_name`, `operate_time`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT b.warehouse_id, b.store_id, i.product_id, i.product_code, i.product_name, i.unit,
       '2', i.qualified_qty,
       (SELECT IFNULL(SUM(i2.qualified_qty), 0)
        FROM `wms_inbound_order` b2
        JOIN `wms_inbound_item` i2 ON i2.deleted = 0 AND i2.inbound_id = b2.id
        WHERE b2.deleted = 0 AND b2.source_type = 'init' AND b2.status = '2'
          AND b2.warehouse_id = b.warehouse_id AND i2.product_id = i.product_id AND b2.id < b.id),
       (SELECT IFNULL(SUM(i3.qualified_qty), 0)
        FROM `wms_inbound_order` b3
        JOIN `wms_inbound_item` i3 ON i3.deleted = 0 AND i3.inbound_id = b3.id
        WHERE b3.deleted = 0 AND b3.source_type = 'init' AND b3.status = '2'
          AND b3.warehouse_id = b.warehouse_id AND i3.product_id = i.product_id AND b3.id <= b.id),
       'init', b.id, b.inbound_no, b.operator_id, b.operator_name, b.inbound_time, '期初回补', NOW(), NOW(), 0
FROM `wms_inbound_order` b
JOIN `wms_inbound_item` i ON i.deleted = 0 AND i.inbound_id = b.id
WHERE b.deleted = 0 AND b.source_type = 'init' AND b.status = '2'
  AND NOT EXISTS (SELECT 1 FROM `wms_inventory_log` l
                  WHERE l.deleted = 0 AND l.source_type = 'init'
                    AND l.source_id = b.id AND l.product_id = i.product_id);

-- ------------------------------------------------------------
-- 4) 管理端菜单与动作码（一级目录 + 3 个页面）
--    组件路径必须与 supply-chain-admin/src/views 下的文件一一对应
--    按 menu_code 幂等、父级 ID 现取不写死：二期的出库单菜单挂进同一个目录，
--    两个脚本谁先跑都能收敛，也不会因为号段被占用而整段失效
-- ------------------------------------------------------------
INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT 0, '仓储管理', 'wms', 'directory', NULL, 'Box', '/wms', '', NULL, 4, '0', '0', '门店仓储（库存/入库/流水）', NOW(), NOW(), 0;

-- 已存在时刷新到与前端一致，并复活被逻辑删除的目录（uk_menu_code 会挡住重建）
UPDATE `sys_menu`
SET parent_id = 0, menu_name = '仓储管理', menu_type = 'directory', icon = 'Box', path = '/wms',
    component = '', permission = NULL, sort_order = 4, visible = '0', status = '0',
    remark = '门店仓储（库存/入库/流水）', deleted = 0, update_time = NOW()
WHERE `menu_code` = 'wms';

SET @wms_dir_id = (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'wms' AND `deleted` = 0 LIMIT 1);

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @wms_dir_id, '门店库存', 'wms_inventory', 'menu', NULL, 'Goods', '/wms/inventory', 'wms/inventory/index', 'wmsInventory:view',
       1, '0', '0', '门店库存与库存流水', NOW(), NOW(), 0
FROM DUAL WHERE @wms_dir_id IS NOT NULL;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @wms_dir_id, '入库单', 'wms_inbound', 'menu', NULL, 'Download', '/wms/inbound', 'wms/inbound/index', 'wmsInbound:view',
       2, '0', '0', '采购收货自动生成的入库单', NOW(), NOW(), 0
FROM DUAL WHERE @wms_dir_id IS NOT NULL;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @wms_dir_id, '库存流水', 'wms_inventory_log', 'menu', NULL, 'Tickets', '/wms/log', 'wms/log/index', 'wmsLog:view',
       3, '0', '0', '库存变动明细，账实核对依据', NOW(), NOW(), 0
FROM DUAL WHERE @wms_dir_id IS NOT NULL;

-- 已存在时刷新路由与权限并重新挂回仓储目录；不动 sort_order，二期会把库存流水排到出库单之后
UPDATE `sys_menu`
SET parent_id = @wms_dir_id, menu_name = '门店库存', icon = 'Goods', path = '/wms/inventory',
    component = 'wms/inventory/index', permission = 'wmsInventory:view', visible = '0', status = '0',
    remark = '门店库存与库存流水', deleted = 0, update_time = NOW()
WHERE `menu_code` = 'wms_inventory' AND @wms_dir_id IS NOT NULL;

UPDATE `sys_menu`
SET parent_id = @wms_dir_id, menu_name = '入库单', icon = 'Download', path = '/wms/inbound',
    component = 'wms/inbound/index', permission = 'wmsInbound:view', visible = '0', status = '0',
    remark = '采购收货自动生成的入库单', deleted = 0, update_time = NOW()
WHERE `menu_code` = 'wms_inbound' AND @wms_dir_id IS NOT NULL;

UPDATE `sys_menu`
SET parent_id = @wms_dir_id, menu_name = '库存流水', icon = 'Tickets', path = '/wms/log',
    component = 'wms/log/index', permission = 'wmsLog:view', visible = '0', status = '0',
    remark = '库存变动明细，账实核对依据', deleted = 0, update_time = NOW()
WHERE `menu_code` = 'wms_inventory_log' AND @wms_dir_id IS NOT NULL;

-- 系统管理后移一位，让仓储紧跟采购管理
UPDATE `sys_menu` SET sort_order = 5 WHERE id = 11 AND deleted = 0;

-- 只补超级管理员与采购运营，门店/供应商角色不参与管理端仓储页
INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT r.id, m.id FROM `sys_role` r
JOIN `sys_menu` m ON m.deleted = 0
    AND m.`menu_code` IN ('wms', 'wms_inventory', 'wms_inbound', 'wms_inventory_log')
WHERE r.id IN (1, 2);

-- ------------------------------------------------------------
-- 4.1) 落库结果自检
--    第 2、3 节的插入由存量数据驱动，库里没有对应门店/收货记录时只会显示
--    Affected rows: 0，分不清是没数据还是脚本没执行，这里一次把状态摊开
-- ------------------------------------------------------------
SELECT '门店未建门店仓的数量' AS item,
       (SELECT COUNT(*) FROM `store` s
        WHERE s.deleted = 0
          AND NOT EXISTS (SELECT 1 FROM `wms_warehouse` w WHERE w.deleted = 0 AND w.store_id = s.id)) AS cnt,
       IF((SELECT COUNT(*) FROM `store` s
           WHERE s.deleted = 0
             AND NOT EXISTS (SELECT 1 FROM `wms_warehouse` w WHERE w.deleted = 0 AND w.store_id = s.id)) = 0,
          'OK', '重跑第 2 节') AS status
UNION ALL
SELECT '期初入库单（source_type=init）张数',
       (SELECT COUNT(*) FROM `wms_inbound_order` WHERE deleted = 0 AND source_type = 'init'),
       CONCAT('待回补收货记录 ',
              (SELECT COUNT(*) FROM `receiving_record` r
               WHERE r.deleted = 0 AND r.status IN ('1', '2')),
              ' 张；收货确认已自动生成的不计入回补')
UNION ALL
SELECT '仓储菜单行数（应为 4）',
       (SELECT COUNT(*) FROM `sys_menu` WHERE deleted = 0
          AND `menu_code` IN ('wms', 'wms_inventory', 'wms_inbound', 'wms_inventory_log')),
       IF((SELECT COUNT(*) FROM `sys_menu` WHERE deleted = 0
             AND `menu_code` IN ('wms', 'wms_inventory', 'wms_inbound', 'wms_inventory_log')) = 4,
          'OK', '重跑第 4 节；若仍不足 4，看下一行的错位签名')
UNION ALL
SELECT '路由为 /wms 但 menu_code 不是 wms* 的行数（应为 0）',
       (SELECT COUNT(*) FROM `sys_menu` WHERE deleted = 0 AND `path` LIKE '/wms%'
          AND `menu_code` NOT LIKE 'wms%'),
       IF((SELECT COUNT(*) FROM `sys_menu` WHERE deleted = 0 AND `path` LIKE '/wms%'
             AND `menu_code` NOT LIKE 'wms%') = 0,
          'OK', '固定 ID 写法覆盖过既有菜单，执行 2026-11-20-menu-repair.sql 修正')
UNION ALL
SELECT '角色 1/2 的仓储菜单授权行数（应为 8）',
       (SELECT COUNT(*) FROM `sys_role_menu` rm
        JOIN `sys_menu` m ON m.id = rm.menu_id AND m.deleted = 0
        WHERE rm.role_id IN (1, 2)
          AND m.`menu_code` IN ('wms', 'wms_inventory', 'wms_inbound', 'wms_inventory_log')),
       IF((SELECT COUNT(*) FROM `sys_role_menu` rm
           JOIN `sys_menu` m ON m.id = rm.menu_id AND m.deleted = 0
           WHERE rm.role_id IN (1, 2)
             AND m.`menu_code` IN ('wms', 'wms_inventory', 'wms_inbound', 'wms_inventory_log')) = 8,
          'OK', '重跑第 4 节授权段');

-- ------------------------------------------------------------
-- 5) 校验（执行后手工核对，注释状态）
-- ------------------------------------------------------------
-- SELECT COUNT(*) AS warehouse_cnt FROM wms_warehouse WHERE deleted = 0;
-- SELECT COUNT(*) AS init_inbound_cnt FROM wms_inbound_order WHERE deleted = 0 AND source_type = 'init';
-- SELECT COUNT(*) AS negative_inventory FROM wms_inventory WHERE deleted = 0 AND quantity < 0;
-- 账实核对：流水累计应等于库存行数量
-- SELECT v.warehouse_id, v.product_id, v.quantity, IFNULL(SUM(l.change_qty), 0) AS log_sum
-- FROM wms_inventory v
-- LEFT JOIN wms_inventory_log l ON l.deleted = 0 AND l.warehouse_id = v.warehouse_id AND l.product_id = v.product_id
-- WHERE v.deleted = 0
-- GROUP BY v.warehouse_id, v.product_id, v.quantity
-- HAVING v.quantity <> IFNULL(SUM(l.change_qty), 0);
