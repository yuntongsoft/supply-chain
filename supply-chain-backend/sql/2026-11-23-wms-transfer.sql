-- ============================================================
-- 门店仓储（WMS）四期：门店调拨（调出扣减 + 调入在途占用，收货只解锁）
-- 日期：2026-11-23    分支：wms-dev
--
-- 执行方式（脚本可重复执行）：
--   mysql -uroot -p supply_chain < 2026-11-23-wms-transfer.sql
--
-- 内容：
--   1) 2 张 wms_ 表：调拨单、调拨明细
--   2) 列注释：locked_qty 由「恒为 0」改为调拨在途占用；入库单状态补 0-待收货；
--      流水/出库单来源补 wms_transfer_order
--   3) 管理端「调拨单」菜单与 wmsTransfer:* 动作码，授权超级管理员与采购运营
--   4) 演示数据：待审核 / 待收货（在途）/ 已驳回 / 已作废 各一张
--
-- 约定：
--   - 审核即成对入账：同一事务内调出店 quantity-q 写流水 9，调入店 quantity+q 且
--     locked_qty+q 写流水 4；可用量 = quantity - locked_qty，出库/盘亏扣减与盘点账面基准
--     都按可用量校验。调入店确认收货只解锁，不再改 quantity。
--   - 调拨单是唯一入口：审核通过时自动成对生成出库单（类型沿用 0/2，状态已出库）与
--     入库单（类型 4-调拨入库，状态 0-待收货）；不开放手工登记 0/2 类型出库单。
--   - 作废只作用于待审核（0→4）；在途与已完成单据不反向冲销，异常请走盘点差异。
--   - 菜单不写死 ID，按 menu_code 幂等（uk_menu_code 唯一）。
--   - 演示数据里「待收货」那张会真实产生调出/调入两侧流水与在途占用，
--     保证「库存行数量 = 该仓库该商品流水累计」这条不变量不被种子破坏；
--     整段演示数据放在一个事务里，失败即整体回滚。
-- ============================================================

-- ------------------------------------------------------------
-- 0) 依赖自检（先跑这段，看 status 列再往下执行）
-- ------------------------------------------------------------
SELECT dependency, status FROM (
    SELECT 1 AS ord, '一期表 wms_inventory / wms_inventory_log' AS dependency,
           IF((SELECT COUNT(*) FROM information_schema.tables
               WHERE table_schema = DATABASE()
                 AND table_name IN ('wms_inventory', 'wms_inventory_log')) = 2,
             'OK', 'MISSING：本库没跑过一期，先执行 2026-11-18-wms-inbound-inventory.sql 再执行本脚本') AS status
    UNION ALL
    SELECT 2, '二期表 wms_outbound_order / wms_outbound_item',
           IF((SELECT COUNT(*) FROM information_schema.tables
               WHERE table_schema = DATABASE()
                 AND table_name IN ('wms_outbound_order', 'wms_outbound_item')) = 2,
             'OK', 'MISSING：调拨审核要生成出库单，先执行 2026-11-19-wms-outbound.sql')
    UNION ALL
    SELECT 3, '仓储目录 sys_menu.menu_code = wms（未删除）',
           IF(EXISTS(SELECT 1 FROM sys_menu WHERE deleted = 0 AND menu_code = 'wms'),
             'OK', 'MISSING：调拨单菜单无父级，第 3 节的 4 条插入会全部跳过')
    UNION ALL
    SELECT 4, '仓储目录被逻辑删除（menu_code = wms 且 deleted = 1）',
           IF(EXISTS(SELECT 1 FROM sys_menu WHERE deleted = 1 AND menu_code = 'wms'),
             'EXISTS：uk_menu_code 会吞掉重建，第 3 节已就地复活该目录', '无')
    UNION ALL
    SELECT 5, '角色 1 与 2（超级管理员 / 采购运营）',
           IF((SELECT COUNT(*) FROM sys_role WHERE id IN (1, 2) AND deleted = 0) = 2,
             'OK', 'MISSING：第 3 节的角色授权不会生效')
    UNION ALL
    SELECT 6, '演示数据前置：2 家启用门店 + 有 quantity>=2 的在库商品',
           IF((SELECT COUNT(*) FROM `store` WHERE deleted = 0 AND status = '0') >= 2
              AND EXISTS(SELECT 1 FROM `wms_inventory` WHERE deleted = 0 AND quantity >= 2),
             'OK', 'EMPTY：调拨功能不受影响，第 4 节演示单不生成')
) d ORDER BY ord;

-- ------------------------------------------------------------
-- 1) 表结构
-- ------------------------------------------------------------

CREATE TABLE IF NOT EXISTS `wms_transfer_order` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '调拨单ID',
  `transfer_no` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '调拨单号',
  `transfer_type` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL DEFAULT '2' COMMENT '调拨类型: 0-门店配送 2-调拨出库（沿用出库类型码值）',
  `source_type` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL DEFAULT 'manual' COMMENT '来源: manual-总部代登记 store_submit-门店发起',
  `from_store_id` bigint NOT NULL COMMENT '调出门店ID',
  `from_warehouse_id` bigint NOT NULL COMMENT '调出门店仓ID',
  `to_store_id` bigint NOT NULL COMMENT '调入门店ID',
  `to_warehouse_id` bigint NOT NULL COMMENT '调入门店仓ID',
  `total_items` int NOT NULL DEFAULT 0 COMMENT '调拨商品项数',
  `total_qty` decimal(10, 2) NOT NULL DEFAULT 0.00 COMMENT '调拨数量合计（商品单位不统一，仅作账面登记）',
  `total_amount` decimal(12, 2) NOT NULL DEFAULT 0.00 COMMENT '调拨金额合计',
  `status` varchar(32) NOT NULL DEFAULT '0' COMMENT '状态: 0-待审核 1-待收货 2-已完成 3-已驳回 4-已作废',
  `outbound_id` bigint NULL DEFAULT NULL COMMENT '审核通过时生成的调出出库单ID',
  `outbound_no` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '调出出库单号',
  `inbound_id` bigint NULL DEFAULT NULL COMMENT '审核通过时生成的调入入库单ID（待收货）',
  `inbound_no` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '调入入库单号',
  `transfer_time` datetime NULL DEFAULT NULL COMMENT '审核通过、调出扣减与调入在途入账时间',
  `receive_time` datetime NULL DEFAULT NULL COMMENT '调入店确认收货时间',
  `operator_id` bigint NULL DEFAULT NULL COMMENT '发起人ID',
  `operator_name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '发起人名称',
  `audit_id` bigint NULL DEFAULT NULL COMMENT '审核人ID',
  `audit_name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '审核人名称',
  `audit_time` datetime NULL DEFAULT NULL COMMENT '审核时间',
  `audit_remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '审核意见（驳回时必填）',
  `receive_operator_id` bigint NULL DEFAULT NULL COMMENT '收货人ID',
  `receive_operator_name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '收货人名称',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '备注',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_transfer_no`(`transfer_no` ASC, (IF(`deleted` = 0, 0, NULL))) USING BTREE,
  INDEX `idx_from_store`(`from_store_id` ASC, `deleted` ASC, `create_time` ASC) USING BTREE,
  INDEX `idx_to_store`(`to_store_id` ASC, `deleted` ASC, `status` ASC) USING BTREE,
  INDEX `idx_status`(`status` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '门店调拨单表' ROW_FORMAT = DYNAMIC;

CREATE TABLE IF NOT EXISTS `wms_transfer_item` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '调拨明细ID',
  `transfer_id` bigint NOT NULL COMMENT '调拨单ID',
  `product_id` bigint NOT NULL COMMENT '商品ID',
  `product_code` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '商品编码',
  `product_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '商品名称',
  `specification` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '规格',
  `unit` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '单位',
  `book_qty` decimal(10, 2) NOT NULL DEFAULT 0.00 COMMENT '登记时调出仓库可用数量快照（仅作展示，审核按实时可用量校验）',
  `transfer_qty` decimal(10, 2) NOT NULL DEFAULT 0.00 COMMENT '调拨数量',
  `unit_price` decimal(10, 2) NULL DEFAULT NULL COMMENT '单价（最近合格入库价、商品参考成本依次取值，仅用于金额登记）',
  `amount` decimal(12, 2) NOT NULL DEFAULT 0.00 COMMENT '金额 = 调拨数量 × 单价',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '备注',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_transfer`(`transfer_id` ASC) USING BTREE,
  INDEX `idx_product`(`product_id` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '门店调拨明细表' ROW_FORMAT = DYNAMIC;

-- ------------------------------------------------------------
-- 2) 列注释
-- ------------------------------------------------------------
ALTER TABLE `wms_inventory`
  MODIFY COLUMN `locked_qty` decimal(10, 2) NOT NULL DEFAULT 0.00 COMMENT '占用数量（调拨在途占用），可用数量 = quantity - locked_qty';

ALTER TABLE `wms_inbound_order`
  MODIFY COLUMN `status` varchar(32) NOT NULL DEFAULT '2' COMMENT '状态: 0-待收货(调拨入库) 2-已入库 3-已作废';

ALTER TABLE `wms_inventory_log`
  MODIFY COLUMN `source_type` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL DEFAULT '' COMMENT '来源单据类型: wms_inbound_order-入库单 wms_outbound_order-出库单 wms_stocktake_order-盘点单 wms_transfer_order-调拨单 init-期初回补入库单';

ALTER TABLE `wms_outbound_order`
  MODIFY COLUMN `outbound_type` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL DEFAULT '3' COMMENT '出库类型: 0-门店配送 1-采购退货 2-调拨出库 3-其他出库 4-报损出库 5-领用出库；0/2 由调拨单审核生成',
  MODIFY COLUMN `source_type` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL DEFAULT 'manual' COMMENT '来源单据类型: manual-总部代登记 store_submit-门店发起 wms_transfer_order-调拨单自动生成';

-- ------------------------------------------------------------
-- 3) 管理端菜单与动作码（调拨单页面 + 3 个按钮权限）
--    组件路径必须与 supply-chain-admin/src/views/wms/transfer/index.vue 一一对应
-- ------------------------------------------------------------
UPDATE `sys_menu` SET deleted = 0, status = '0', update_time = NOW()
WHERE `menu_code` = 'wms' AND deleted = 1;

SET @wms_parent_id = (SELECT m.id FROM `sys_menu` m WHERE m.deleted = 0 AND m.menu_code = 'wms' LIMIT 1);

SELECT IF(@wms_parent_id IS NULL,
          'SKIP：没有 deleted=0 的仓储目录，调拨单菜单未写入，补跑 2026-11-18-wms-inbound-inventory.sql 后重跑本节',
          CONCAT('OK：仓储目录 menu_id = ', @wms_parent_id)) AS step_3_parent_check;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @wms_parent_id, '调拨单', 'wms_transfer', 'menu', NULL, 'Switch', '/wms/transfer', 'wms/transfer/index', 'wmsTransfer:view',
       5, '0', '0', '门店间调拨的审核、在途跟踪与收货结果', NOW(), NOW(), 0
FROM DUAL WHERE @wms_parent_id IS NOT NULL;

-- 菜单已存在时刷新路由与权限，保证重复执行后与前端页面一致
UPDATE `sys_menu`
SET parent_id = IFNULL(@wms_parent_id, parent_id),
    menu_name = '调拨单', icon = 'Switch', path = '/wms/transfer', component = 'wms/transfer/index',
    permission = 'wmsTransfer:view', sort_order = 5, visible = '0', status = '0',
    remark = '门店间调拨的审核、在途跟踪与收货结果', deleted = 0, update_time = NOW()
WHERE `menu_code` = 'wms_transfer';

-- 调拨单排在盘点单之后，库存流水顺延一位
UPDATE `sys_menu` SET sort_order = 6, update_time = NOW()
WHERE deleted = 0 AND `menu_code` = 'wms_inventory_log' AND sort_order < 6;

UPDATE `sys_menu` SET deleted = 0, update_time = NOW()
WHERE `menu_code` IN ('wms_transfer_create', 'wms_transfer_audit', 'wms_transfer_cancel') AND deleted = 1;

SET @wms_transfer_id = (SELECT m.id FROM `sys_menu` m WHERE m.deleted = 0 AND m.menu_code = 'wms_transfer' LIMIT 1);

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @wms_transfer_id, '新建调拨单', 'wms_transfer_create', 'button', NULL, NULL, NULL, NULL, 'wmsTransfer:create',
       1, '1', '0', '调拨单-总部代登记与门店发起', NOW(), NOW(), 0
FROM DUAL WHERE @wms_transfer_id IS NOT NULL;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @wms_transfer_id, '审核调拨单', 'wms_transfer_audit', 'button', NULL, NULL, NULL, NULL, 'wmsTransfer:audit',
       2, '1', '0', '调拨单-审核通过即两侧入账并生成出库/入库单', NOW(), NOW(), 0
FROM DUAL WHERE @wms_transfer_id IS NOT NULL;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @wms_transfer_id, '作废调拨单', 'wms_transfer_cancel', 'button', NULL, NULL, NULL, NULL, 'wmsTransfer:cancel',
       3, '1', '0', '调拨单-作废待审核单据', NOW(), NOW(), 0
FROM DUAL WHERE @wms_transfer_id IS NOT NULL;

INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT r.id, m.id FROM `sys_role` r
JOIN `sys_menu` m ON m.deleted = 0
    AND m.`menu_code` IN ('wms', 'wms_transfer', 'wms_transfer_create', 'wms_transfer_audit', 'wms_transfer_cancel')
WHERE r.id IN (1, 2);

-- 菜单落库结果自检：应为 5 行（仓储目录 + 调拨单 + 3 个按钮），granted_roles 至少含 1 与 2
SELECT m.menu_code, m.id AS menu_id, m.parent_id, m.menu_type, m.permission,
       (SELECT GROUP_CONCAT(r.id ORDER BY r.id) FROM `sys_role_menu` rm
         JOIN `sys_role` r ON r.id = rm.role_id WHERE rm.menu_id = m.id) AS granted_roles
FROM `sys_menu` m
WHERE m.deleted = 0
  AND m.menu_code IN ('wms', 'wms_transfer', 'wms_transfer_create', 'wms_transfer_audit', 'wms_transfer_cancel')
ORDER BY m.menu_type DESC, m.sort_order;

-- ------------------------------------------------------------
-- 4) 演示数据
--    调出店取有 quantity>=2 在库商品的门店，调入店取另一家启用门店；
--    四张单覆盖 待审核 / 待收货 / 已驳回 / 已作废，只有「待收货」那张动库存。
--    待收货单：调出 -1、调入 +1 并锁定 1（在途），出库单已出库、入库单待收货；
--    调入店确认收货后解锁，即变成已完成，可作为收货链的现场验证数据。
--    整段放在事务里，重复执行按单号与流水守卫跳过，不会把库存改两遍。
-- ------------------------------------------------------------
SET @demo_from_store_id = (SELECT v.store_id FROM `wms_inventory` v
    JOIN `store` s ON s.deleted = 0 AND s.id = v.store_id AND s.status = '0'
    WHERE v.deleted = 0 AND v.quantity >= 2
    ORDER BY v.store_id, v.product_id LIMIT 1);
SET @demo_from_warehouse_id = (SELECT w.id FROM `wms_warehouse` w
    WHERE w.deleted = 0 AND w.store_id = @demo_from_store_id LIMIT 1);
SET @demo_product_id = (SELECT v.product_id FROM `wms_inventory` v
    WHERE v.deleted = 0 AND v.warehouse_id = @demo_from_warehouse_id AND v.quantity >= 2
    ORDER BY v.product_id LIMIT 1);
SET @demo_from_qty = (SELECT v.quantity FROM `wms_inventory` v
    WHERE v.deleted = 0 AND v.warehouse_id = @demo_from_warehouse_id AND v.product_id = @demo_product_id LIMIT 1);
-- 调拨明细的 book_qty 记录登记时可用量，与运行时 buildItems 口径一致
SET @demo_from_available_qty = (SELECT v.quantity - v.locked_qty FROM `wms_inventory` v
    WHERE v.deleted = 0 AND v.warehouse_id = @demo_from_warehouse_id AND v.product_id = @demo_product_id LIMIT 1);
SET @demo_to_store_id = (SELECT s.id FROM `store` s
    WHERE s.deleted = 0 AND s.status = '0' AND s.id <> IFNULL(@demo_from_store_id, 0)
    ORDER BY s.id LIMIT 1);
SET @demo_price = (SELECT p.reference_price FROM `product` p
    WHERE p.deleted = 0 AND p.id = @demo_product_id);
SET @demo_store_account_id = (SELECT a.id FROM `store_account` a
    WHERE a.deleted = 0 AND a.store_id = @demo_from_store_id ORDER BY a.id LIMIT 1);
SET @demo_store_account_name = (SELECT IFNULL(a.contact_name, a.account) FROM `store_account` a
    WHERE a.deleted = 0 AND a.store_id = @demo_from_store_id ORDER BY a.id LIMIT 1);
SET @demo_admin_id = (SELECT u.id FROM `sys_user` u WHERE u.deleted = 0 ORDER BY u.id LIMIT 1);
SET @demo_admin_name = (SELECT IFNULL(u.real_name, u.username) FROM `sys_user` u
    WHERE u.deleted = 0 ORDER BY u.id LIMIT 1);

-- 调入店可能还没开通门店仓，按 ensureWarehouse 的规则补建，保证演示单两侧都有仓库
INSERT INTO `wms_warehouse`
    (`warehouse_code`, `warehouse_name`, `warehouse_type`, `store_id`, `address`,
     `contact_name`, `contact_phone`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT CONCAT('SW', s.store_code), CONCAT(s.store_name, '门店仓'), '0', s.id, IFNULL(s.address, ''),
       IFNULL(s.contact_name, ''), IFNULL(s.contact_phone, ''), s.status, '门店收货自动入库的目标仓库', NOW(), NOW(), 0
FROM `store` s
WHERE s.deleted = 0 AND s.id = @demo_to_store_id
  AND NOT EXISTS (SELECT 1 FROM `wms_warehouse` w WHERE w.deleted = 0 AND w.store_id = s.id);

SET @demo_to_warehouse_id = (SELECT w.id FROM `wms_warehouse` w
    WHERE w.deleted = 0 AND w.store_id = @demo_to_store_id LIMIT 1);

-- 调入仓可能没有该商品库存行，先补一条空行；在途数量随后落在这一行上
INSERT INTO `wms_inventory`
    (`warehouse_id`, `store_id`, `product_id`, `product_code`, `product_name`, `specification`, `unit`,
     `quantity`, `locked_qty`, `unit_cost`, `version`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @demo_to_warehouse_id, @demo_to_store_id, v.product_id, IFNULL(v.product_code, ''), IFNULL(v.product_name, ''),
       IFNULL(v.specification, ''), IFNULL(v.unit, ''), 0, 0, 0, 0, '', NOW(), NOW(), 0
FROM `wms_inventory` v
WHERE v.deleted = 0 AND v.warehouse_id = @demo_from_warehouse_id AND v.product_id = @demo_product_id
  AND @demo_to_warehouse_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM `wms_inventory` t
                  WHERE t.deleted = 0 AND t.warehouse_id = @demo_to_warehouse_id AND t.product_id = v.product_id);

SET @demo_to_book_qty = (SELECT v.quantity FROM `wms_inventory` v
    WHERE v.deleted = 0 AND v.warehouse_id = @demo_to_warehouse_id AND v.product_id = @demo_product_id LIMIT 1);
-- 空行补建失败（例如调入仓不存在）时按 0 计，演示段末尾的自检会提示
SET @demo_to_book_qty = IFNULL(@demo_to_book_qty, 0);

START TRANSACTION;

-- 4.1 待审核：总部代登记，审核前不动库存
INSERT IGNORE INTO `wms_transfer_order`
    (`transfer_no`, `transfer_type`, `source_type`, `from_store_id`, `from_warehouse_id`, `to_store_id`, `to_warehouse_id`,
     `total_items`, `total_qty`, `total_amount`, `status`,
     `outbound_id`, `outbound_no`, `inbound_id`, `inbound_no`, `transfer_time`, `receive_time`,
     `operator_id`, `operator_name`, `audit_id`, `audit_name`, `audit_time`, `audit_remark`,
     `receive_operator_id`, `receive_operator_name`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT 'TRDEMO20261123001', '2', 'manual', @demo_from_store_id, @demo_from_warehouse_id, @demo_to_store_id, @demo_to_warehouse_id,
       1, 1.00, ROUND(IFNULL(@demo_price, 0) * 1.00, 2), '0',
       NULL, '', NULL, '', NULL, NULL,
       @demo_admin_id, @demo_admin_name, NULL, NULL, NULL, '',
       NULL, '', '邻店缺货，拟调拨应急', NOW(), NOW(), 0
FROM DUAL WHERE @demo_from_store_id IS NOT NULL AND @demo_to_store_id IS NOT NULL AND @demo_product_id IS NOT NULL;

INSERT IGNORE INTO `wms_transfer_item`
    (`transfer_id`, `product_id`, `product_code`, `product_name`, `specification`, `unit`,
     `book_qty`, `transfer_qty`, `unit_price`, `amount`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT o.id, v.product_id, IFNULL(v.product_code, ''), IFNULL(v.product_name, ''), IFNULL(v.specification, ''), IFNULL(v.unit, ''),
       @demo_from_available_qty, 1.00, @demo_price, ROUND(IFNULL(@demo_price, 0) * 1.00, 2), '', NOW(), NOW(), 0
FROM `wms_transfer_order` o
JOIN `wms_inventory` v ON v.deleted = 0 AND v.warehouse_id = @demo_from_warehouse_id AND v.product_id = @demo_product_id
WHERE o.deleted = 0 AND o.`transfer_no` = 'TRDEMO20261123001'
  AND NOT EXISTS (SELECT 1 FROM `wms_transfer_item` i WHERE i.deleted = 0 AND i.transfer_id = o.id AND i.product_id = v.product_id);

-- 4.2 待收货：已审核，调出 -1、调入 +1 并在途锁定 1，出库单已出库、入库单待收货
--     可用量快照取自 4.2 改账前的库存行；重跑时库存已变，但流水守卫会跳过改账
INSERT IGNORE INTO `wms_transfer_order`
    (`transfer_no`, `transfer_type`, `source_type`, `from_store_id`, `from_warehouse_id`, `to_store_id`, `to_warehouse_id`,
     `total_items`, `total_qty`, `total_amount`, `status`,
     `outbound_id`, `outbound_no`, `inbound_id`, `inbound_no`, `transfer_time`, `receive_time`,
     `operator_id`, `operator_name`, `audit_id`, `audit_name`, `audit_time`, `audit_remark`,
     `receive_operator_id`, `receive_operator_name`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT 'TRDEMO20261123002', '2', 'store_submit', @demo_from_store_id, @demo_from_warehouse_id, @demo_to_store_id, @demo_to_warehouse_id,
       1, 1.00, ROUND(IFNULL(@demo_price, 0) * 1.00, 2), '1',
       NULL, '', NULL, '', NOW(), NULL,
       @demo_store_account_id, @demo_store_account_name, @demo_admin_id, @demo_admin_name, NOW(), '',
       NULL, '', '门店间调拨，待调入店确认收货', NOW(), NOW(), 0
FROM DUAL WHERE @demo_from_store_id IS NOT NULL AND @demo_to_store_id IS NOT NULL AND @demo_product_id IS NOT NULL;

INSERT IGNORE INTO `wms_transfer_item`
    (`transfer_id`, `product_id`, `product_code`, `product_name`, `specification`, `unit`,
     `book_qty`, `transfer_qty`, `unit_price`, `amount`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT o.id, v.product_id, IFNULL(v.product_code, ''), IFNULL(v.product_name, ''), IFNULL(v.specification, ''), IFNULL(v.unit, ''),
       @demo_from_available_qty, 1.00, @demo_price, ROUND(IFNULL(@demo_price, 0) * 1.00, 2), '', NOW(), NOW(), 0
FROM `wms_transfer_order` o
JOIN `wms_inventory` v ON v.deleted = 0 AND v.warehouse_id = @demo_from_warehouse_id AND v.product_id = @demo_product_id
WHERE o.deleted = 0 AND o.`transfer_no` = 'TRDEMO20261123002'
  AND NOT EXISTS (SELECT 1 FROM `wms_transfer_item` i WHERE i.deleted = 0 AND i.transfer_id = o.id AND i.product_id = v.product_id);

-- 调出出库单（类型 2-调拨出库，已出库）
INSERT IGNORE INTO `wms_outbound_order`
    (`outbound_no`, `warehouse_id`, `store_id`, `outbound_type`, `source_type`, `source_no`,
     `order_id`, `supplier_id`, `supplier_name`, `total_qty`, `total_amount`, `outbound_time`, `status`,
     `operator_id`, `operator_name`, `audit_id`, `audit_name`, `audit_time`, `audit_remark`,
     `evidence_images`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT 'OBDEMO20261123001', @demo_from_warehouse_id, @demo_from_store_id, '2', 'wms_transfer_order', 'TRDEMO20261123002',
       NULL, NULL, '', 1.00, ROUND(IFNULL(@demo_price, 0) * 1.00, 2), NOW(), '1',
       @demo_store_account_id, @demo_store_account_name, @demo_admin_id, @demo_admin_name, NOW(), '调拨审核自动生成',
       '', '门店调拨出库', NOW(), NOW(), 0
FROM DUAL WHERE @demo_from_store_id IS NOT NULL AND @demo_product_id IS NOT NULL;

INSERT IGNORE INTO `wms_outbound_item`
    (`outbound_id`, `order_item_id`, `product_id`, `product_code`, `product_name`, `specification`, `unit`,
     `outbound_qty`, `unit_price`, `amount`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT o.id, NULL, v.product_id, IFNULL(v.product_code, ''), IFNULL(v.product_name, ''), IFNULL(v.specification, ''), IFNULL(v.unit, ''),
       1.00, @demo_price, ROUND(IFNULL(@demo_price, 0) * 1.00, 2), '', NOW(), NOW(), 0
FROM `wms_outbound_order` o
JOIN `wms_inventory` v ON v.deleted = 0 AND v.warehouse_id = @demo_from_warehouse_id AND v.product_id = @demo_product_id
WHERE o.deleted = 0 AND o.`outbound_no` = 'OBDEMO20261123001'
  AND NOT EXISTS (SELECT 1 FROM `wms_outbound_item` i WHERE i.deleted = 0 AND i.outbound_id = o.id AND i.product_id = v.product_id);

-- 调入入库单（类型 4-调拨入库，待收货）
INSERT IGNORE INTO `wms_inbound_order`
    (`inbound_no`, `warehouse_id`, `store_id`, `inbound_type`, `source_type`, `source_id`, `source_no`,
     `order_id`, `supplier_id`, `supplier_name`, `total_qty`, `total_amount`, `inbound_time`, `status`,
     `operator_id`, `operator_name`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT 'INDEMO20261123001', @demo_to_warehouse_id, @demo_to_store_id, '4', 'wms_transfer_order', t.id, t.transfer_no,
       NULL, NULL, '', 1.00, ROUND(IFNULL(@demo_price, 0) * 1.00, 2), NULL, '0',
       @demo_admin_id, @demo_admin_name, '门店调拨待收货', NOW(), NOW(), 0
FROM `wms_transfer_order` t
WHERE t.deleted = 0 AND t.`transfer_no` = 'TRDEMO20261123002' AND @demo_to_warehouse_id IS NOT NULL;

INSERT IGNORE INTO `wms_inbound_item`
    (`inbound_id`, `receiving_item_id`, `order_item_id`, `product_id`, `product_code`, `product_name`, `specification`, `unit`,
     `expected_qty`, `received_qty`, `qualified_qty`, `damaged_qty`, `shortage_qty`,
     `unit_price`, `amount`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT b.id, NULL, NULL, v.product_id, IFNULL(v.product_code, ''), IFNULL(v.product_name, ''), IFNULL(v.specification, ''), IFNULL(v.unit, ''),
       1.00, 1.00, 1.00, 0.00, 0.00, @demo_price, ROUND(IFNULL(@demo_price, 0) * 1.00, 2), '', NOW(), NOW(), 0
FROM `wms_inbound_order` b
JOIN `wms_inventory` v ON v.deleted = 0 AND v.warehouse_id = @demo_from_warehouse_id AND v.product_id = @demo_product_id
WHERE b.deleted = 0 AND b.`inbound_no` = 'INDEMO20261123001'
  AND NOT EXISTS (SELECT 1 FROM `wms_inbound_item` i WHERE i.deleted = 0 AND i.inbound_id = b.id AND i.product_id = v.product_id);

-- 出库扣减（change_type 9）：调出仓 -1
UPDATE `wms_inventory` v
SET v.quantity = v.quantity - 1.00, v.version = v.version + 1, v.update_time = NOW()
WHERE v.deleted = 0 AND v.warehouse_id = @demo_from_warehouse_id AND v.product_id = @demo_product_id
  AND v.quantity >= 1
  AND NOT EXISTS (SELECT 1 FROM `wms_inventory_log` l
                  WHERE l.deleted = 0 AND l.source_type = 'wms_transfer_order'
                    AND l.source_no = 'TRDEMO20261123002' AND l.product_id = v.product_id);

-- 调入入账（change_type 4）并锁定在途：调入仓 +1、locked_qty +1
UPDATE `wms_inventory` v
SET v.quantity = v.quantity + 1.00, v.locked_qty = v.locked_qty + 1.00,
    v.version = v.version + 1, v.update_time = NOW()
WHERE v.deleted = 0 AND v.warehouse_id = @demo_to_warehouse_id AND v.product_id = @demo_product_id
  AND NOT EXISTS (SELECT 1 FROM `wms_inventory_log` l
                  WHERE l.deleted = 0 AND l.source_type = 'wms_transfer_order'
                    AND l.source_no = 'TRDEMO20261123002' AND l.product_id = v.product_id);

INSERT IGNORE INTO `wms_inventory_log`
    (`warehouse_id`, `store_id`, `product_id`, `product_code`, `product_name`, `unit`,
     `change_type`, `change_qty`, `before_qty`, `after_qty`, `source_type`, `source_id`, `source_no`,
     `operator_id`, `operator_name`, `operate_time`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @demo_from_warehouse_id, @demo_from_store_id, v.product_id, IFNULL(v.product_code, ''), IFNULL(v.product_name, ''), IFNULL(v.unit, ''),
       '9', -1.00, @demo_from_qty, @demo_from_qty - 1.00, 'wms_transfer_order', t.id, t.transfer_no,
       @demo_admin_id, @demo_admin_name, t.transfer_time, '调拨出库', NOW(), NOW(), 0
FROM `wms_transfer_order` t
JOIN `wms_inventory` v ON v.deleted = 0 AND v.warehouse_id = @demo_from_warehouse_id AND v.product_id = @demo_product_id
WHERE t.deleted = 0 AND t.`transfer_no` = 'TRDEMO20261123002' AND @demo_from_qty IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM `wms_inventory_log` l
                  WHERE l.deleted = 0 AND l.source_type = 'wms_transfer_order'
                    AND l.source_no = 'TRDEMO20261123002' AND l.product_id = @demo_product_id AND l.change_type = '9');

INSERT IGNORE INTO `wms_inventory_log`
    (`warehouse_id`, `store_id`, `product_id`, `product_code`, `product_name`, `unit`,
     `change_type`, `change_qty`, `before_qty`, `after_qty`, `source_type`, `source_id`, `source_no`,
     `operator_id`, `operator_name`, `operate_time`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @demo_to_warehouse_id, @demo_to_store_id, v.product_id, IFNULL(v.product_code, ''), IFNULL(v.product_name, ''), IFNULL(v.unit, ''),
       '4', 1.00, @demo_to_book_qty, @demo_to_book_qty + 1.00, 'wms_transfer_order', t.id, t.transfer_no,
       @demo_admin_id, @demo_admin_name, t.transfer_time, '调拨入库（在途）', NOW(), NOW(), 0
FROM `wms_transfer_order` t
JOIN `wms_inventory` v ON v.deleted = 0 AND v.warehouse_id = @demo_to_warehouse_id AND v.product_id = @demo_product_id
WHERE t.deleted = 0 AND t.`transfer_no` = 'TRDEMO20261123002'
  AND NOT EXISTS (SELECT 1 FROM `wms_inventory_log` l
                  WHERE l.deleted = 0 AND l.source_type = 'wms_transfer_order'
                    AND l.source_no = 'TRDEMO20261123002' AND l.product_id = @demo_product_id AND l.change_type = '4');

-- 回填调拨单与两张凭证的关联
UPDATE `wms_transfer_order` t
JOIN `wms_outbound_order` o ON o.deleted = 0 AND o.`outbound_no` = 'OBDEMO20261123001'
JOIN `wms_inbound_order` b ON b.deleted = 0 AND b.`inbound_no` = 'INDEMO20261123001'
SET t.outbound_id = o.id, t.outbound_no = o.outbound_no, t.inbound_id = b.id, t.inbound_no = b.inbound_no,
    t.update_time = NOW()
WHERE t.deleted = 0 AND t.`transfer_no` = 'TRDEMO20261123002';

-- 4.3 已驳回：门店发起，总部驳回并留审核意见，库存不动
INSERT IGNORE INTO `wms_transfer_order`
    (`transfer_no`, `transfer_type`, `source_type`, `from_store_id`, `from_warehouse_id`, `to_store_id`, `to_warehouse_id`,
     `total_items`, `total_qty`, `total_amount`, `status`,
     `outbound_id`, `outbound_no`, `inbound_id`, `inbound_no`, `transfer_time`, `receive_time`,
     `operator_id`, `operator_name`, `audit_id`, `audit_name`, `audit_time`, `audit_remark`,
     `receive_operator_id`, `receive_operator_name`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT 'TRDEMO20261123003', '2', 'store_submit', @demo_from_store_id, @demo_from_warehouse_id, @demo_to_store_id, @demo_to_warehouse_id,
       1, 1.00, ROUND(IFNULL(@demo_price, 0) * 1.00, 2), '3',
       NULL, '', NULL, '', NULL, NULL,
       @demo_store_account_id, @demo_store_account_name, @demo_admin_id, @demo_admin_name, NOW(),
       '调出店库存需先保障本店销售，暂不调拨',
       NULL, '', '邻店调拨申请', NOW(), NOW(), 0
FROM DUAL WHERE @demo_from_store_id IS NOT NULL AND @demo_to_store_id IS NOT NULL AND @demo_product_id IS NOT NULL;

INSERT IGNORE INTO `wms_transfer_item`
    (`transfer_id`, `product_id`, `product_code`, `product_name`, `specification`, `unit`,
     `book_qty`, `transfer_qty`, `unit_price`, `amount`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT o.id, v.product_id, IFNULL(v.product_code, ''), IFNULL(v.product_name, ''), IFNULL(v.specification, ''), IFNULL(v.unit, ''),
       @demo_from_available_qty, 1.00, @demo_price, ROUND(IFNULL(@demo_price, 0) * 1.00, 2), '', NOW(), NOW(), 0
FROM `wms_transfer_order` o
JOIN `wms_inventory` v ON v.deleted = 0 AND v.warehouse_id = @demo_from_warehouse_id AND v.product_id = @demo_product_id
WHERE o.deleted = 0 AND o.`transfer_no` = 'TRDEMO20261123003'
  AND NOT EXISTS (SELECT 1 FROM `wms_transfer_item` i WHERE i.deleted = 0 AND i.transfer_id = o.id AND i.product_id = v.product_id);

-- 4.4 已作废：总部代登记后作废，未产生库存变动
INSERT IGNORE INTO `wms_transfer_order`
    (`transfer_no`, `transfer_type`, `source_type`, `from_store_id`, `from_warehouse_id`, `to_store_id`, `to_warehouse_id`,
     `total_items`, `total_qty`, `total_amount`, `status`,
     `outbound_id`, `outbound_no`, `inbound_id`, `inbound_no`, `transfer_time`, `receive_time`,
     `operator_id`, `operator_name`, `audit_id`, `audit_name`, `audit_time`, `audit_remark`,
     `receive_operator_id`, `receive_operator_name`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT 'TRDEMO20261123004', '0', 'manual', @demo_from_store_id, @demo_from_warehouse_id, @demo_to_store_id, @demo_to_warehouse_id,
       1, 1.00, ROUND(IFNULL(@demo_price, 0) * 1.00, 2), '4',
       NULL, '', NULL, '', NULL, NULL,
       @demo_admin_id, @demo_admin_name, NULL, NULL, NULL, '',
       NULL, '', '重复登记，作废处理', NOW(), NOW(), 0
FROM DUAL WHERE @demo_from_store_id IS NOT NULL AND @demo_to_store_id IS NOT NULL AND @demo_product_id IS NOT NULL;

INSERT IGNORE INTO `wms_transfer_item`
    (`transfer_id`, `product_id`, `product_code`, `product_name`, `specification`, `unit`,
     `book_qty`, `transfer_qty`, `unit_price`, `amount`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT o.id, v.product_id, IFNULL(v.product_code, ''), IFNULL(v.product_name, ''), IFNULL(v.specification, ''), IFNULL(v.unit, ''),
       @demo_from_available_qty, 1.00, @demo_price, ROUND(IFNULL(@demo_price, 0) * 1.00, 2), '', NOW(), NOW(), 0
FROM `wms_transfer_order` o
JOIN `wms_inventory` v ON v.deleted = 0 AND v.warehouse_id = @demo_from_warehouse_id AND v.product_id = @demo_product_id
WHERE o.deleted = 0 AND o.`transfer_no` = 'TRDEMO20261123004'
  AND NOT EXISTS (SELECT 1 FROM `wms_transfer_item` i WHERE i.deleted = 0 AND i.transfer_id = o.id AND i.product_id = v.product_id);

COMMIT;

-- 演示数据自检：0 条不是失败，只说明库里没有满足条件的门店或在库商品
SELECT (SELECT COUNT(*) FROM `wms_transfer_order` WHERE deleted = 0 AND `transfer_no` LIKE 'TRDEMO%') AS demo_orders,
       (SELECT COUNT(*) FROM `wms_inventory_log` WHERE deleted = 0 AND source_type = 'wms_transfer_order') AS transfer_logs,
       IF(@demo_from_store_id IS NULL,
          'SKIPPED：没有 quantity>=2 的在库商品，演示单不生成（功能不受影响）',
          IF(@demo_to_store_id IS NULL,
             'PARTIAL：没有第二家启用门店，调拨演示单需两家门店',
             'OK：4 张演示单齐了（待审核 1、待收货 1、已驳回 1、已作废 1），待收货单应有 2 条流水')) AS demo_status;

-- 待收货演示单的两侧库存必须已入账且调入侧锁定 1，否则说明 4.2 只跑了一半
SELECT t.transfer_no, t.status,
       (SELECT v.quantity FROM `wms_inventory` v WHERE v.deleted = 0 AND v.warehouse_id = t.from_warehouse_id AND v.product_id = (SELECT i.product_id FROM `wms_transfer_item` i WHERE i.deleted = 0 AND i.transfer_id = t.id LIMIT 1)) AS from_qty,
       (SELECT v.quantity FROM `wms_inventory` v WHERE v.deleted = 0 AND v.warehouse_id = t.to_warehouse_id AND v.product_id = (SELECT i.product_id FROM `wms_transfer_item` i WHERE i.deleted = 0 AND i.transfer_id = t.id LIMIT 1)) AS to_qty,
       (SELECT v.locked_qty FROM `wms_inventory` v WHERE v.deleted = 0 AND v.warehouse_id = t.to_warehouse_id AND v.product_id = (SELECT i.product_id FROM `wms_transfer_item` i WHERE i.deleted = 0 AND i.transfer_id = t.id LIMIT 1)) AS to_locked_qty,
       IF((SELECT COUNT(*) FROM `wms_inventory_log` l WHERE l.deleted = 0 AND l.source_type = 'wms_transfer_order' AND l.source_id = t.id) = 2,
          'OK', 'CHECK：待收货单应有调出/调入两条流水') AS log_status
FROM `wms_transfer_order` t
WHERE t.deleted = 0 AND t.`transfer_no` = 'TRDEMO20261123002';

-- ------------------------------------------------------------
-- 5) 校验（执行后手工核对，注释状态）
-- ------------------------------------------------------------
-- SELECT `status`, COUNT(*) AS cnt FROM `wms_transfer_order` WHERE deleted = 0 GROUP BY `status`;
-- 调拨单状态为待收货/已完成时必须有成对的出库单与入库单
-- SELECT t.transfer_no, t.status, o.outbound_no, b.inbound_no, b.status AS inbound_status
-- FROM `wms_transfer_order` t
-- LEFT JOIN `wms_outbound_order` o ON o.deleted = 0 AND o.id = t.outbound_id
-- LEFT JOIN `wms_inbound_order` b ON b.deleted = 0 AND b.id = t.inbound_id
-- WHERE t.deleted = 0 AND t.`status` IN ('1', '2');
-- 在途单据的调入仓必须有对应数量的 locked_qty
-- SELECT t.transfer_no, i.product_id, i.transfer_qty, v.quantity, v.locked_qty
-- FROM `wms_transfer_order` t
-- JOIN `wms_transfer_item` i ON i.deleted = 0 AND i.transfer_id = t.id
-- LEFT JOIN `wms_inventory` v ON v.deleted = 0 AND v.warehouse_id = t.to_warehouse_id AND v.product_id = i.product_id
-- WHERE t.deleted = 0 AND t.`status` = '1' AND IFNULL(v.locked_qty, 0) < i.transfer_qty;
-- 账实核对：流水累计应等于库存行数量（与一期脚本同一条）
-- SELECT v.warehouse_id, v.product_id, v.quantity, IFNULL(SUM(l.change_qty), 0) AS log_sum
-- FROM `wms_inventory` v
-- LEFT JOIN `wms_inventory_log` l ON l.deleted = 0 AND l.warehouse_id = v.warehouse_id AND l.product_id = v.product_id
-- WHERE v.deleted = 0
-- GROUP BY v.warehouse_id, v.product_id, v.quantity
-- HAVING v.quantity <> IFNULL(SUM(l.change_qty), 0);
