-- ============================================================
-- 门店仓储（WMS）二期：出库单（报损 / 领用 / 退供 / 其他）
-- 日期：2026-11-19    分支：wms-dev
--
-- 执行方式（脚本可重复执行）：
--   mysql -uroot -p supply_chain < 2026-11-19-wms-outbound.sql
--
-- 内容：
--   1) 2 张 wms_ 表：出库单、出库明细
--   2) wms_inventory_log 列注释补充出库来源与流水类型 14（不改列结构）
--   3) 管理端「出库单」菜单与 wmsOutbound:* 动作码，授权超级管理员与采购运营
--   4) 演示数据：待审核 / 已驳回 / 已作废三种状态，均不动库存
--
-- 约定：
--   - 出库为资产流出，单据先进待审核，总部审核通过才在同一事务里逐条扣库存并写流水。
--   - 作废只作用于待审核单（0→3）；已出库单据的反向冲销留给流水类型 14，本期只占位不写入。
--   - 菜单不写死 ID，按 menu_code 幂等（uk_menu_code 唯一），避免与既有菜单号段冲突。
--   - 唯一索引沿用本仓既有写法 (IF(deleted = 0, 0, NULL))，逻辑删除后不占用单号。
--   - 演示数据不造「已出库」样本：该状态必须有配平的库存流水，靠界面操作产生，
--     否则「库存行数量 = 该仓库该商品流水累计」这条不变量会被种子破坏。
-- ============================================================

-- ------------------------------------------------------------
-- 0) 依赖自检（先跑这段，看 status 列再往下执行）
--    菜单段挂在「仓储管理」目录下，演示数据段取 wms_inventory 的在库商品。
--    前置数据缺失时后面的插入会被守卫跳过，客户端只显示 Affected rows: 0，
--    看不出是没跑一期脚本还是已经执行过，所以把缺项先摊开。
--    只查 information_schema / sys_menu / sys_role，一期表缺失时也不会报错中断。
-- ------------------------------------------------------------
SELECT dependency, status FROM (
    SELECT 1 AS ord, '一期表 wms_inventory_log' AS dependency,
           IF(EXISTS(SELECT 1 FROM information_schema.tables
                     WHERE table_schema = DATABASE() AND table_name = 'wms_inventory_log'),
             'OK', 'MISSING：本库没跑过一期，先执行 2026-11-18-wms-inbound-inventory.sql 再执行本脚本') AS status
    UNION ALL
    SELECT 2, '仓储目录 sys_menu.menu_code = wms（未删除）',
           IF(EXISTS(SELECT 1 FROM sys_menu WHERE deleted = 0 AND menu_code = 'wms'),
             'OK', 'MISSING：出库单菜单无父级，第 3 节的 4 条插入会全部跳过')
    UNION ALL
    SELECT 3, '仓储目录被逻辑删除（menu_code = wms 且 deleted = 1）',
           IF(EXISTS(SELECT 1 FROM sys_menu WHERE deleted = 1 AND menu_code = 'wms'),
             'EXISTS：uk_menu_code 会吞掉重建，第 3 节已就地复活该目录', '无')
    UNION ALL
    SELECT 4, '角色 1 与 2（超级管理员 / 采购运营）',
           IF((SELECT COUNT(*) FROM sys_role WHERE id IN (1, 2) AND deleted = 0) = 2,
             'OK', 'MISSING：第 3 节的角色授权不会生效')
) d ORDER BY ord;

-- ------------------------------------------------------------
-- 1) 表结构
-- ------------------------------------------------------------

CREATE TABLE IF NOT EXISTS `wms_outbound_order` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '出库单ID',
  `outbound_no` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '出库单号',
  `warehouse_id` bigint NOT NULL COMMENT '出库仓库ID（门店出库即出门店仓）',
  `store_id` bigint NOT NULL COMMENT '门店ID（冗余，便于门店端免联表查询）',
  `outbound_type` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL DEFAULT '3' COMMENT '出库类型: 0-门店配送(调拨期预留) 1-采购退货 2-调拨出库(调拨期预留) 3-其他出库 4-报损出库 5-领用出库',
  `source_type` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL DEFAULT 'manual' COMMENT '来源单据类型: manual-总部代登记 store_submit-门店发起',
  `source_no` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '来源单据编号，采购退货为采购单号',
  `order_id` bigint NULL DEFAULT NULL COMMENT '采购单ID（采购退货必填，用于超退校验）',
  `supplier_id` bigint NULL DEFAULT NULL COMMENT '供应商ID（采购退货回填）',
  `supplier_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '供应商名称',
  `total_qty` decimal(10, 2) NOT NULL DEFAULT 0.00 COMMENT '出库数量合计（商品单位不统一，仅作账面登记，不可跨行展示）',
  `total_amount` decimal(12, 2) NOT NULL DEFAULT 0.00 COMMENT '出库总金额',
  `outbound_time` datetime NULL DEFAULT NULL COMMENT '出库时间（审核通过扣减库存时写入）',
  `status` varchar(32) NOT NULL DEFAULT '0' COMMENT '状态: 0-待审核 1-已出库 2-已驳回 3-已作废',
  `operator_id` bigint NULL DEFAULT NULL COMMENT '发起人ID',
  `operator_name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '发起人名称',
  `audit_id` bigint NULL DEFAULT NULL COMMENT '审核人ID',
  `audit_name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '审核人名称',
  `audit_time` datetime NULL DEFAULT NULL COMMENT '审核时间',
  `audit_remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '审核意见（驳回时必填）',
  `evidence_images` varchar(2000) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '证据图片文件ID(JSON数组)，报损建议上传',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '备注',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_outbound_no`(`outbound_no` ASC, (IF(`deleted` = 0, 0, NULL))) USING BTREE,
  INDEX `idx_store_time`(`store_id` ASC, `deleted` ASC, `outbound_time` ASC) USING BTREE,
  INDEX `idx_warehouse`(`warehouse_id` ASC) USING BTREE,
  INDEX `idx_order`(`order_id` ASC) USING BTREE,
  INDEX `idx_type_status`(`outbound_type` ASC, `status` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '出库单表' ROW_FORMAT = DYNAMIC;

CREATE TABLE IF NOT EXISTS `wms_outbound_item` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '出库明细ID',
  `outbound_id` bigint NOT NULL COMMENT '出库单ID',
  `order_item_id` bigint NULL DEFAULT NULL COMMENT '采购单明细ID（采购退货必填，用于按行核对已退数量）',
  `product_id` bigint NOT NULL COMMENT '商品ID',
  `product_code` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '商品编码',
  `product_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '商品名称',
  `specification` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '规格',
  `unit` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '单位',
  `outbound_qty` decimal(10, 2) NOT NULL DEFAULT 0.00 COMMENT '出库数量',
  `unit_price` decimal(10, 2) NULL DEFAULT NULL COMMENT '出库单价（按采购明细单价、登记入参单价、最近合格入库单价、商品参考成本依次取值）',
  `amount` decimal(12, 2) NULL DEFAULT 0.00 COMMENT '出库金额（出库数量*单价）',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '备注',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_outbound`(`outbound_id` ASC) USING BTREE,
  INDEX `idx_product`(`product_id` ASC) USING BTREE,
  INDEX `idx_order_item`(`order_item_id` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '出库单明细表' ROW_FORMAT = DYNAMIC;

-- ------------------------------------------------------------
-- 2) 流水表注释：补出库来源与流水类型 14
-- ------------------------------------------------------------
ALTER TABLE `wms_inventory_log`
  MODIFY COLUMN `change_type` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL DEFAULT '' COMMENT '变动类型: 1-采购入库 2-期初入库 3-盘盈入库 4-调拨入库 5-其他入库 6-退货入库 7-报损出库 8-盘亏出库 9-调拨出库 10-退供出库 11-领用出库 12-其他出库 13-入库作废回滚 14-出库作废回滚(预留)',
  MODIFY COLUMN `source_type` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL DEFAULT '' COMMENT '来源单据类型: wms_inbound_order-入库单 wms_outbound_order-出库单 init-期初回补入库单';

-- ------------------------------------------------------------
-- 3) 管理端菜单与动作码（出库单页面 + 3 个按钮权限）
--    组件路径必须与 supply-chain-admin/src/views/wms/outbound/index.vue 一一对应
-- ------------------------------------------------------------
-- 仓储目录被逻辑删除时，uk_menu_code 会挡住重建、父级 ID 也取不到，这里就地复活
UPDATE `sys_menu` SET deleted = 0, status = '0', update_time = NOW()
WHERE `menu_code` = 'wms' AND deleted = 1;

SET @wms_parent_id = (SELECT m.id FROM `sys_menu` m WHERE m.deleted = 0 AND m.menu_code = 'wms' LIMIT 1);

-- 父级缺失时下面四条插入会被守卫跳过，客户端只显示 Affected rows: 0 看不出原因，
-- 所以把判断结果打到结果页；缺的是哪一项由第 0 节说明
SELECT IF(@wms_parent_id IS NULL,
          'SKIP：没有 deleted=0 的仓储目录，出库单菜单未写入，补跑 2026-11-18-wms-inbound-inventory.sql 后重跑本节',
          CONCAT('OK：仓储目录 menu_id = ', @wms_parent_id)) AS step_3_parent_check;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @wms_parent_id, '出库单', 'wms_outbound', 'menu', NULL, 'Upload', '/wms/outbound', 'wms/outbound/index', 'wmsOutbound:view',
       3, '0', '0', '报损、领用、退供等出库申请与审核', NOW(), NOW(), 0
FROM DUAL WHERE @wms_parent_id IS NOT NULL;

-- 菜单已存在时刷新路由与权限，保证重复执行后与前端页面一致；
-- 早期父级缺失导致 parent_id 为空的行在这里重新挂回仓储目录
UPDATE `sys_menu`
SET parent_id = IFNULL(@wms_parent_id, parent_id),
    menu_name = '出库单', icon = 'Upload', path = '/wms/outbound', component = 'wms/outbound/index',
    permission = 'wmsOutbound:view', sort_order = 3, visible = '0', status = '0',
    remark = '报损、领用、退供等出库申请与审核', deleted = 0, update_time = NOW()
WHERE `menu_code` = 'wms_outbound';

-- 出库单排在入库单之后，库存流水顺延一位
UPDATE `sys_menu` SET sort_order = 4, update_time = NOW()
WHERE deleted = 0 AND `menu_code` = 'wms_inventory_log' AND sort_order < 4;

-- 按钮行被逻辑删除后同样只会命中 uk_menu_code，插入前先把 deleted 置回
UPDATE `sys_menu` SET deleted = 0, update_time = NOW()
WHERE `menu_code` IN ('wms_outbound_create', 'wms_outbound_audit', 'wms_outbound_cancel') AND deleted = 1;

SET @wms_outbound_id = (SELECT m.id FROM `sys_menu` m WHERE m.deleted = 0 AND m.menu_code = 'wms_outbound' LIMIT 1);

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @wms_outbound_id, '发起出库', 'wms_outbound_create', 'button', NULL, NULL, NULL, NULL, 'wmsOutbound:create',
       1, '1', '0', '出库单-总部代登记与门店发起', NOW(), NOW(), 0
FROM DUAL WHERE @wms_outbound_id IS NOT NULL;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @wms_outbound_id, '审核出库单', 'wms_outbound_audit', 'button', NULL, NULL, NULL, NULL, 'wmsOutbound:audit',
       2, '1', '0', '出库单-审核通过或驳回', NOW(), NOW(), 0
FROM DUAL WHERE @wms_outbound_id IS NOT NULL;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @wms_outbound_id, '作废出库单', 'wms_outbound_cancel', 'button', NULL, NULL, NULL, NULL, 'wmsOutbound:cancel',
       3, '1', '0', '出库单-作废待审核单据', NOW(), NOW(), 0
FROM DUAL WHERE @wms_outbound_id IS NOT NULL;

-- 只补超级管理员与采购运营，门店/供应商角色不参与管理端出库页；
-- 仓储目录一并授权，缺了目录授权时前端菜单树里看不到出库单
INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT r.id, m.id FROM `sys_role` r
JOIN `sys_menu` m ON m.deleted = 0
    AND m.`menu_code` IN ('wms', 'wms_outbound', 'wms_outbound_create', 'wms_outbound_audit', 'wms_outbound_cancel')
WHERE r.id IN (1, 2);

-- 菜单落库结果自检：应为 5 行（仓储目录 + 出库单 + 3 个按钮），granted_roles 至少含 1 与 2
SELECT m.menu_code, m.id AS menu_id, m.parent_id, m.menu_type, m.permission,
       (SELECT GROUP_CONCAT(r.id ORDER BY r.id) FROM `sys_role_menu` rm
         JOIN `sys_role` r ON r.id = rm.role_id WHERE rm.menu_id = m.id) AS granted_roles
FROM `sys_menu` m
WHERE m.deleted = 0
  AND m.menu_code IN ('wms', 'wms_outbound', 'wms_outbound_create', 'wms_outbound_audit', 'wms_outbound_cancel')
ORDER BY m.menu_type DESC, m.sort_order;

-- ------------------------------------------------------------
-- 4) 演示数据
--    取一家有在库商品的门店，造 待审核 / 已驳回 / 已作废 三种状态各一张，
--    三种状态都不写库存流水，重复执行按单号（uk_outbound_no）跳过
-- ------------------------------------------------------------
SET @demo_store_id = (SELECT v.store_id FROM `wms_inventory` v
    JOIN `store` s ON s.deleted = 0 AND s.id = v.store_id
    WHERE v.deleted = 0 AND v.quantity > 0
    ORDER BY v.store_id, v.product_id LIMIT 1);
SET @demo_warehouse_id = (SELECT w.id FROM `wms_warehouse` w
    WHERE w.deleted = 0 AND w.store_id = @demo_store_id LIMIT 1);
SET @demo_store_account_id = (SELECT a.id FROM `store_account` a
    WHERE a.deleted = 0 AND a.store_id = @demo_store_id ORDER BY a.id LIMIT 1);
SET @demo_store_account_name = (SELECT IFNULL(a.contact_name, a.account) FROM `store_account` a
    WHERE a.deleted = 0 AND a.store_id = @demo_store_id ORDER BY a.id LIMIT 1);
SET @demo_admin_id = (SELECT u.id FROM `sys_user` u WHERE u.deleted = 0 ORDER BY u.id LIMIT 1);
SET @demo_admin_name = (SELECT IFNULL(u.real_name, u.username) FROM `sys_user` u
    WHERE u.deleted = 0 ORDER BY u.id LIMIT 1);
-- 两个在库商品，出库数量都小于其当前库存，便于在界面上真跑一遍审核
SET @demo_product_1 = (SELECT v.product_id FROM `wms_inventory` v
    WHERE v.deleted = 0 AND v.warehouse_id = @demo_warehouse_id AND v.quantity >= 5
    ORDER BY v.product_id LIMIT 1);
SET @demo_product_2 = (SELECT v.product_id FROM `wms_inventory` v
    WHERE v.deleted = 0 AND v.warehouse_id = @demo_warehouse_id AND v.quantity >= 3
      AND v.product_id <> IFNULL(@demo_product_1, 0)
    ORDER BY v.product_id LIMIT 1);

-- 4.1 待审核：门店发起报损出库
INSERT IGNORE INTO `wms_outbound_order`
    (`outbound_no`, `warehouse_id`, `store_id`, `outbound_type`, `source_type`, `source_no`,
     `order_id`, `supplier_id`, `supplier_name`, `total_qty`, `total_amount`, `outbound_time`, `status`,
     `operator_id`, `operator_name`, `audit_id`, `audit_name`, `audit_time`, `audit_remark`,
     `evidence_images`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT 'OBDEMO20261119001', @demo_warehouse_id, @demo_store_id, '4', 'store_submit', '',
       NULL, NULL, '', 2.00, ROUND(IFNULL(p.reference_price, 0) * 2.00, 2), NULL, '0',
       @demo_store_account_id, @demo_store_account_name, NULL, NULL, NULL, '',
       NULL, '冷柜故障，叶菜类腐烂报损', NOW(), NOW(), 0
FROM `product` p
WHERE @demo_store_id IS NOT NULL AND @demo_warehouse_id IS NOT NULL AND p.deleted = 0 AND p.id = @demo_product_1;

INSERT IGNORE INTO `wms_outbound_item`
    (`outbound_id`, `order_item_id`, `product_id`, `product_code`, `product_name`, `specification`, `unit`,
     `outbound_qty`, `unit_price`, `amount`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT o.id, NULL, p.id, IFNULL(p.product_code, ''), IFNULL(p.product_name, ''), IFNULL(p.specification, ''), IFNULL(p.unit, ''),
       2.00, p.reference_price, ROUND(IFNULL(p.reference_price, 0) * 2.00, 2), '', NOW(), NOW(), 0
FROM `wms_outbound_order` o
JOIN `product` p ON p.deleted = 0 AND p.id = @demo_product_1
WHERE o.deleted = 0 AND o.`outbound_no` = 'OBDEMO20261119001';

-- 4.2 待审核：总部代登记领用出库
INSERT IGNORE INTO `wms_outbound_order`
    (`outbound_no`, `warehouse_id`, `store_id`, `outbound_type`, `source_type`, `source_no`,
     `order_id`, `supplier_id`, `supplier_name`, `total_qty`, `total_amount`, `outbound_time`, `status`,
     `operator_id`, `operator_name`, `audit_id`, `audit_name`, `audit_time`, `audit_remark`,
     `evidence_images`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT 'OBDEMO20261119002', @demo_warehouse_id, @demo_store_id, '5', 'manual', '',
       NULL, NULL, '', 1.00, ROUND(IFNULL(p.reference_price, 0) * 1.00, 2), NULL, '0',
       @demo_admin_id, @demo_admin_name, NULL, NULL, NULL, '',
       NULL, '门店试吃活动领用', NOW(), NOW(), 0
FROM `product` p
WHERE @demo_store_id IS NOT NULL AND @demo_warehouse_id IS NOT NULL AND @demo_product_2 IS NOT NULL AND p.deleted = 0 AND p.id = @demo_product_2;

INSERT IGNORE INTO `wms_outbound_item`
    (`outbound_id`, `order_item_id`, `product_id`, `product_code`, `product_name`, `specification`, `unit`,
     `outbound_qty`, `unit_price`, `amount`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT o.id, NULL, p.id, IFNULL(p.product_code, ''), IFNULL(p.product_name, ''), IFNULL(p.specification, ''), IFNULL(p.unit, ''),
       1.00, p.reference_price, ROUND(IFNULL(p.reference_price, 0) * 1.00, 2), '', NOW(), NOW(), 0
FROM `wms_outbound_order` o
JOIN `product` p ON p.deleted = 0 AND p.id = @demo_product_2
WHERE o.deleted = 0 AND o.`outbound_no` = 'OBDEMO20261119002';

-- 4.3 已驳回：门店发起其他出库，总部驳回并留审核意见
INSERT IGNORE INTO `wms_outbound_order`
    (`outbound_no`, `warehouse_id`, `store_id`, `outbound_type`, `source_type`, `source_no`,
     `order_id`, `supplier_id`, `supplier_name`, `total_qty`, `total_amount`, `outbound_time`, `status`,
     `operator_id`, `operator_name`, `audit_id`, `audit_name`, `audit_time`, `audit_remark`,
     `evidence_images`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT 'OBDEMO20261119003', @demo_warehouse_id, @demo_store_id, '3', 'store_submit', '',
       NULL, NULL, '', 5.00, ROUND(IFNULL(p.reference_price, 0) * 5.00, 2), NULL, '2',
       @demo_store_account_id, @demo_store_account_name, @demo_admin_id, @demo_admin_name, NOW(),
       '出库数量与现场盘点不符，请核实后重新提交',
       NULL, '门店赠品出库', NOW(), NOW(), 0
FROM `product` p
WHERE @demo_store_id IS NOT NULL AND @demo_warehouse_id IS NOT NULL AND p.deleted = 0 AND p.id = @demo_product_1;

INSERT IGNORE INTO `wms_outbound_item`
    (`outbound_id`, `order_item_id`, `product_id`, `product_code`, `product_name`, `specification`, `unit`,
     `outbound_qty`, `unit_price`, `amount`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT o.id, NULL, p.id, IFNULL(p.product_code, ''), IFNULL(p.product_name, ''), IFNULL(p.specification, ''), IFNULL(p.unit, ''),
       5.00, p.reference_price, ROUND(IFNULL(p.reference_price, 0) * 5.00, 2), '', NOW(), NOW(), 0
FROM `wms_outbound_order` o
JOIN `product` p ON p.deleted = 0 AND p.id = @demo_product_1
WHERE o.deleted = 0 AND o.`outbound_no` = 'OBDEMO20261119003';

-- 4.4 已作废：总部代登记报损后作废，未产生库存变动
INSERT IGNORE INTO `wms_outbound_order`
    (`outbound_no`, `warehouse_id`, `store_id`, `outbound_type`, `source_type`, `source_no`,
     `order_id`, `supplier_id`, `supplier_name`, `total_qty`, `total_amount`, `outbound_time`, `status`,
     `operator_id`, `operator_name`, `audit_id`, `audit_name`, `audit_time`, `audit_remark`,
     `evidence_images`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT 'OBDEMO20261119004', @demo_warehouse_id, @demo_store_id, '4', 'manual', '',
       NULL, NULL, '', 3.00, ROUND(IFNULL(p.reference_price, 0) * 3.00, 2), NULL, '3',
       @demo_admin_id, @demo_admin_name, NULL, NULL, NULL, '',
       NULL, '重复登记，作废处理', NOW(), NOW(), 0
FROM `product` p
WHERE @demo_store_id IS NOT NULL AND @demo_warehouse_id IS NOT NULL AND @demo_product_2 IS NOT NULL AND p.deleted = 0 AND p.id = @demo_product_2;

INSERT IGNORE INTO `wms_outbound_item`
    (`outbound_id`, `order_item_id`, `product_id`, `product_code`, `product_name`, `specification`, `unit`,
     `outbound_qty`, `unit_price`, `amount`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT o.id, NULL, p.id, IFNULL(p.product_code, ''), IFNULL(p.product_name, ''), IFNULL(p.specification, ''), IFNULL(p.unit, ''),
       3.00, p.reference_price, ROUND(IFNULL(p.reference_price, 0) * 3.00, 2), '', NOW(), NOW(), 0
FROM `wms_outbound_order` o
JOIN `product` p ON p.deleted = 0 AND p.id = @demo_product_2
WHERE o.deleted = 0 AND o.`outbound_no` = 'OBDEMO20261119004';

-- 演示数据自检：0 条不是失败，只说明库里没有在库商品或没有两个可用商品，
-- 出库功能本身不依赖这几张单，可在界面上自行发起
SELECT (SELECT COUNT(*) FROM `wms_outbound_order` WHERE deleted = 0 AND `outbound_no` LIKE 'OBDEMO%') AS demo_orders,
       IF(@demo_store_id IS NULL,
          'SKIPPED：wms_inventory 没有 quantity>0 的在库行，演示单不生成（功能不受影响）',
          IF(@demo_product_2 IS NULL,
             'PARTIAL：仓内在库商品不足 2 个，用第二个商品的演示单未生成',
             'OK：4 张演示单齐了（待审核 2、已驳回 1、已作废 1）')) AS demo_status;

-- ------------------------------------------------------------
-- 5) 校验（执行后手工核对，注释状态）
-- ------------------------------------------------------------
-- SELECT `status`, COUNT(*) AS cnt FROM `wms_outbound_order` WHERE deleted = 0 GROUP BY `status`;
-- SELECT o.outbound_no, o.outbound_type, o.`status`, o.store_id, o.total_qty, o.total_amount,
--        i.product_name, i.outbound_qty, i.unit_price, i.amount
-- FROM `wms_outbound_order` o
-- LEFT JOIN `wms_outbound_item` i ON i.deleted = 0 AND i.outbound_id = o.id
-- WHERE o.deleted = 0 AND o.outbound_no LIKE 'OBDEMO%' ORDER BY o.id;
-- 表头合计与明细合计必须一致
-- SELECT o.outbound_no, o.total_qty, SUM(i.outbound_qty) AS item_qty
-- FROM `wms_outbound_order` o JOIN `wms_outbound_item` i ON i.deleted = 0 AND i.outbound_id = o.id
-- WHERE o.deleted = 0 GROUP BY o.outbound_no, o.total_qty HAVING o.total_qty <> SUM(i.outbound_qty);
-- 已出库的出库单必须有对应流水，否则说明扣减与状态推进未同事务
-- SELECT COUNT(*) AS outbound_without_log FROM `wms_outbound_order` o
-- WHERE o.deleted = 0 AND o.`status` = '1'
--   AND NOT EXISTS (SELECT 1 FROM `wms_inventory_log` l
--                   WHERE l.deleted = 0 AND l.source_type = 'wms_outbound_order' AND l.source_id = o.id);
-- 账实核对：流水累计应等于库存行数量（与一期脚本同一条）
-- SELECT v.warehouse_id, v.product_id, v.quantity, IFNULL(SUM(l.change_qty), 0) AS log_sum
-- FROM `wms_inventory` v
-- LEFT JOIN `wms_inventory_log` l ON l.deleted = 0 AND l.warehouse_id = v.warehouse_id AND l.product_id = v.product_id
-- WHERE v.deleted = 0
-- GROUP BY v.warehouse_id, v.product_id, v.quantity
-- HAVING v.quantity <> IFNULL(SUM(l.change_qty), 0);
