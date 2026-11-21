-- ============================================================
-- 门店仓储（WMS）三期：盘点单（抽盘差异 → 盘盈入库 / 盘亏出库）
-- 日期：2026-11-21    分支：wms-dev
--
-- 执行方式（脚本可重复执行）：
--   mysql -uroot -p supply_chain < upgrade_2026_11_21_wms_stocktake.sql
--
-- 内容：
--   1) 2 张 wms_ 表：盘点单、盘点明细
--   2) wms_inventory_log 的 source_type 注释补盘点单来源（不改列结构）
--   3) 管理端「盘点单」菜单与 wmsStocktake:* 动作码，授权超级管理员与采购运营
--   4) 演示数据：待审核 / 已生效 / 已驳回 / 已作废四种状态各一张
--
-- 约定：
--   - 盘点差异直接改账，单据先进待审核，总部审核通过才在同一事务里按库存行重算差异、改数量、写流水。
--   - 审核以库存行的实时数量为准重算差异，登记时的账面快照只作展示，否则提交到审核之间的出入库会让改账结果偏离实盘。
--   - 本期只开放抽盘（stocktake_type = 1）：全盘会把漏盘的商品按 0 计入盘亏，风险大于收益。
--   - 作废只作用于待审核单（0→3）；已生效单据的差异留给重新盘点冲回，不反向删除流水。
--   - 菜单不写死 ID，按 menu_code 幂等（uk_menu_code 唯一），避免与既有菜单号段冲突。
--   - 唯一索引沿用本仓既有写法 (IF(deleted = 0, 0, NULL))，逻辑删除后不占用单号。
--   - 演示数据里「已生效」那张单会同步改库存并补流水，保证
--     「库存行数量 = 该仓库该商品流水累计」这条不变量不被种子破坏。
-- ============================================================

-- ------------------------------------------------------------
-- 0) 依赖自检（先跑这段，看 status 列再往下执行）
--    菜单段挂在「仓储管理」目录下，演示数据段取 wms_inventory 的在库商品。
--    前置数据缺失时后面的插入会被守卫跳过，客户端只显示 Affected rows: 0，
--    看不出是没跑前几期脚本还是已经执行过，所以把缺项先摊开。
--    只查 information_schema / sys_menu / sys_role，前期表缺失时也不会报错中断。
-- ------------------------------------------------------------
SELECT dependency, status FROM (
    SELECT 1 AS ord, '一期表 wms_inventory / wms_inventory_log' AS dependency,
           IF((SELECT COUNT(*) FROM information_schema.tables
               WHERE table_schema = DATABASE()
                 AND table_name IN ('wms_inventory', 'wms_inventory_log')) = 2,
             'OK', 'MISSING：本库没跑过一期，先执行 upgrade_2026_11_wms.sql 再执行本脚本') AS status
    UNION ALL
    SELECT 2, '二期表 wms_outbound_order',
           IF(EXISTS(SELECT 1 FROM information_schema.tables
                     WHERE table_schema = DATABASE() AND table_name = 'wms_outbound_order'),
             'OK', 'MISSING：本期不依赖出库表，仅提示二期脚本 upgrade_2026_11_19_wms_outbound.sql 未执行')
    UNION ALL
    SELECT 3, '仓储目录 sys_menu.menu_code = wms（未删除）',
           IF(EXISTS(SELECT 1 FROM sys_menu WHERE deleted = 0 AND menu_code = 'wms'),
             'OK', 'MISSING：盘点单菜单无父级，第 3 节的 4 条插入会全部跳过')
    UNION ALL
    SELECT 4, '仓储目录被逻辑删除（menu_code = wms 且 deleted = 1）',
           IF(EXISTS(SELECT 1 FROM sys_menu WHERE deleted = 1 AND menu_code = 'wms'),
             'EXISTS：uk_menu_code 会吞掉重建，第 3 节已就地复活该目录', '无')
    UNION ALL
    SELECT 5, '角色 1 与 2（超级管理员 / 采购运营）',
           IF((SELECT COUNT(*) FROM sys_role WHERE id IN (1, 2) AND deleted = 0) = 2,
             'OK', 'MISSING：第 3 节的角色授权不会生效')
    UNION ALL
    SELECT 6, '在库商品（wms_inventory.quantity > 0）',
           IF(EXISTS(SELECT 1 FROM wms_inventory WHERE deleted = 0 AND quantity > 0),
             'OK', 'EMPTY：盘点功能不受影响，第 4 节演示单不生成')
) d ORDER BY ord;

-- ------------------------------------------------------------
-- 1) 表结构
-- ------------------------------------------------------------

CREATE TABLE IF NOT EXISTS `wms_stocktake_order` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '盘点单ID',
  `stocktake_no` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '盘点单号',
  `warehouse_id` bigint NOT NULL COMMENT '盘点仓库ID（门店盘点即盘门店仓）',
  `store_id` bigint NOT NULL COMMENT '门店ID（冗余，便于门店端免联表查询）',
  `stocktake_type` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL DEFAULT '1' COMMENT '盘点类型: 0-全盘(预留，漏盘会被当盘亏) 1-抽盘，本期只开放 1',
  `source_type` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL DEFAULT 'manual' COMMENT '来源: manual-总部代登记 store_submit-门店发起',
  `total_items` int NOT NULL DEFAULT 0 COMMENT '盘点商品项数',
  `diff_items` int NOT NULL DEFAULT 0 COMMENT '有差异的商品项数（审核生效时按实时库存重算回写）',
  `profit_amount` decimal(12, 2) NOT NULL DEFAULT 0.00 COMMENT '盘盈金额合计',
  `loss_amount` decimal(12, 2) NOT NULL DEFAULT 0.00 COMMENT '盘亏金额合计（取绝对值）',
  `diff_amount` decimal(12, 2) NOT NULL DEFAULT 0.00 COMMENT '差异金额净额 = 盘盈 - 盘亏',
  `check_date` date NULL DEFAULT NULL COMMENT '现场清点日期（发起人填写，与审核生效时刻分开）',
  `effective_time` datetime NULL DEFAULT NULL COMMENT '差异生效时间（审核通过改账时写入，同时作为流水业务时间）',
  `status` varchar(32) NOT NULL DEFAULT '0' COMMENT '状态: 0-待审核 1-已生效 2-已驳回 3-已作废',
  `operator_id` bigint NULL DEFAULT NULL COMMENT '发起人ID',
  `operator_name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '发起人名称',
  `audit_id` bigint NULL DEFAULT NULL COMMENT '审核人ID',
  `audit_name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '审核人名称',
  `audit_time` datetime NULL DEFAULT NULL COMMENT '审核时间',
  `audit_remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '审核意见（驳回时必填）',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '备注',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_stocktake_no`(`stocktake_no` ASC, (IF(`deleted` = 0, 0, NULL))) USING BTREE,
  INDEX `idx_store_time`(`store_id` ASC, `deleted` ASC, `effective_time` ASC) USING BTREE,
  INDEX `idx_warehouse`(`warehouse_id` ASC) USING BTREE,
  INDEX `idx_type_status`(`stocktake_type` ASC, `status` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '盘点单表' ROW_FORMAT = DYNAMIC;

CREATE TABLE IF NOT EXISTS `wms_stocktake_item` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '盘点明细ID',
  `stocktake_id` bigint NOT NULL COMMENT '盘点单ID',
  `product_id` bigint NOT NULL COMMENT '商品ID',
  `product_code` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '商品编码',
  `product_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '商品名称',
  `specification` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '规格',
  `unit` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '单位',
  `book_qty` decimal(10, 2) NOT NULL DEFAULT 0.00 COMMENT '账面数量（登记时取库存行数量，审核生效时按实时库存回写）',
  `actual_qty` decimal(10, 2) NOT NULL DEFAULT 0.00 COMMENT '实盘数量（0 表示盘空）',
  `diff_qty` decimal(10, 2) NOT NULL DEFAULT 0.00 COMMENT '差异数量 = 实盘 - 账面（正为盘盈，负为盘亏）',
  `unit_price` decimal(10, 2) NULL DEFAULT NULL COMMENT '单价（按最近合格入库单价、商品参考成本依次取值，仅用于差异估值）',
  `diff_amount` decimal(12, 2) NULL DEFAULT 0.00 COMMENT '差异金额 = 差异数量 × 单价',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '备注',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_stocktake`(`stocktake_id` ASC) USING BTREE,
  INDEX `idx_product`(`product_id` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '盘点单明细表' ROW_FORMAT = DYNAMIC;

-- ------------------------------------------------------------
-- 2) 流水表注释：补盘点单来源
-- ------------------------------------------------------------
ALTER TABLE `wms_inventory_log`
  MODIFY COLUMN `source_type` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL DEFAULT '' COMMENT '来源单据类型: wms_inbound_order-入库单 wms_outbound_order-出库单 wms_stocktake_order-盘点单 init-期初回补入库单';

-- ------------------------------------------------------------
-- 3) 管理端菜单与动作码（盘点单页面 + 3 个按钮权限）
--    组件路径必须与 supply-chain-admin/src/views/wms/stocktake/index.vue 一一对应
-- ------------------------------------------------------------
-- 仓储目录被逻辑删除时，uk_menu_code 会挡住重建、父级 ID 也取不到，这里就地复活
UPDATE `sys_menu` SET deleted = 0, status = '0', update_time = NOW()
WHERE `menu_code` = 'wms' AND deleted = 1;

SET @wms_parent_id = (SELECT m.id FROM `sys_menu` m WHERE m.deleted = 0 AND m.menu_code = 'wms' LIMIT 1);

-- 父级缺失时下面四条插入会被守卫跳过，客户端只显示 Affected rows: 0 看不出原因，
-- 所以把判断结果打到结果页；缺的是哪一项由第 0 节说明
SELECT IF(@wms_parent_id IS NULL,
          'SKIP：没有 deleted=0 的仓储目录，盘点单菜单未写入，补跑 upgrade_2026_11_wms.sql 后重跑本节',
          CONCAT('OK：仓储目录 menu_id = ', @wms_parent_id)) AS step_3_parent_check;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @wms_parent_id, '盘点单', 'wms_stocktake', 'menu', NULL, 'Finished', '/wms/stocktake', 'wms/stocktake/index', 'wmsStocktake:view',
       4, '0', '0', '门店抽盘差异的审核与盘盈盘亏调账', NOW(), NOW(), 0
FROM DUAL WHERE @wms_parent_id IS NOT NULL;

-- 菜单已存在时刷新路由与权限，保证重复执行后与前端页面一致；
-- 早期父级缺失导致 parent_id 为空的行在这里重新挂回仓储目录
UPDATE `sys_menu`
SET parent_id = IFNULL(@wms_parent_id, parent_id),
    menu_name = '盘点单', icon = 'Finished', path = '/wms/stocktake', component = 'wms/stocktake/index',
    permission = 'wmsStocktake:view', sort_order = 4, visible = '0', status = '0',
    remark = '门店抽盘差异的审核与盘盈盘亏调账', deleted = 0, update_time = NOW()
WHERE `menu_code` = 'wms_stocktake';

-- 盘点单排在出库单之后，库存流水顺延一位
UPDATE `sys_menu` SET sort_order = 5, update_time = NOW()
WHERE deleted = 0 AND `menu_code` = 'wms_inventory_log' AND sort_order < 5;

-- 按钮行被逻辑删除后同样只会命中 uk_menu_code，插入前先把 deleted 置回
UPDATE `sys_menu` SET deleted = 0, update_time = NOW()
WHERE `menu_code` IN ('wms_stocktake_create', 'wms_stocktake_audit', 'wms_stocktake_cancel') AND deleted = 1;

SET @wms_stocktake_id = (SELECT m.id FROM `sys_menu` m WHERE m.deleted = 0 AND m.menu_code = 'wms_stocktake' LIMIT 1);

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @wms_stocktake_id, '发起盘点', 'wms_stocktake_create', 'button', NULL, NULL, NULL, NULL, 'wmsStocktake:create',
       1, '1', '0', '盘点单-总部代登记与门店发起', NOW(), NOW(), 0
FROM DUAL WHERE @wms_stocktake_id IS NOT NULL;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @wms_stocktake_id, '审核盘点单', 'wms_stocktake_audit', 'button', NULL, NULL, NULL, NULL, 'wmsStocktake:audit',
       2, '1', '0', '盘点单-审核通过即改账，驳回不动库存', NOW(), NOW(), 0
FROM DUAL WHERE @wms_stocktake_id IS NOT NULL;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @wms_stocktake_id, '作废盘点单', 'wms_stocktake_cancel', 'button', NULL, NULL, NULL, NULL, 'wmsStocktake:cancel',
       3, '1', '0', '盘点单-作废待审核单据', NOW(), NOW(), 0
FROM DUAL WHERE @wms_stocktake_id IS NOT NULL;

-- 只补超级管理员与采购运营，门店/供应商角色不参与管理端盘点页；
-- 仓储目录一并授权，缺了目录授权时前端菜单树里看不到盘点单
INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT r.id, m.id FROM `sys_role` r
JOIN `sys_menu` m ON m.deleted = 0
    AND m.`menu_code` IN ('wms', 'wms_stocktake', 'wms_stocktake_create', 'wms_stocktake_audit', 'wms_stocktake_cancel')
WHERE r.id IN (1, 2);

-- 菜单落库结果自检：应为 5 行（仓储目录 + 盘点单 + 3 个按钮），granted_roles 至少含 1 与 2
SELECT m.menu_code, m.id AS menu_id, m.parent_id, m.menu_type, m.permission,
       (SELECT GROUP_CONCAT(r.id ORDER BY r.id) FROM `sys_role_menu` rm
         JOIN `sys_role` r ON r.id = rm.role_id WHERE rm.menu_id = m.id) AS granted_roles
FROM `sys_menu` m
WHERE m.deleted = 0
  AND m.menu_code IN ('wms', 'wms_stocktake', 'wms_stocktake_create', 'wms_stocktake_audit', 'wms_stocktake_cancel')
ORDER BY m.menu_type DESC, m.sort_order;

-- ------------------------------------------------------------
-- 4) 演示数据
--    取一家有在库商品的门店，造 待审核 / 已生效 / 已驳回 / 已作废 四种状态各一张。
--    只有「已生效」那张会改库存并补流水，其余三种状态都不动库存；
--    重复执行按单号（uk_stocktake_no）与流水守卫跳过，不会把库存改两遍。
--    差异估值单价用商品参考成本，与界面登记时的取价口径一致（无合格入库价时的兜底）。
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
-- 盘亏行取在库数量 >= 2 的商品，改账后仍为非负；盘盈行取同一仓的另一个在库商品
SET @loss_product_id = (SELECT v.product_id FROM `wms_inventory` v
    WHERE v.deleted = 0 AND v.warehouse_id = @demo_warehouse_id AND v.quantity >= 2
    ORDER BY v.product_id LIMIT 1);
SET @profit_product_id = (SELECT v.product_id FROM `wms_inventory` v
    WHERE v.deleted = 0 AND v.warehouse_id = @demo_warehouse_id
      AND v.product_id <> IFNULL(@loss_product_id, 0)
    ORDER BY v.product_id LIMIT 1);
SET @loss_book_qty = (SELECT v.quantity FROM `wms_inventory` v
    WHERE v.deleted = 0 AND v.warehouse_id = @demo_warehouse_id AND v.product_id = @loss_product_id LIMIT 1);
SET @profit_book_qty = (SELECT v.quantity FROM `wms_inventory` v
    WHERE v.deleted = 0 AND v.warehouse_id = @demo_warehouse_id AND v.product_id = @profit_product_id LIMIT 1);
SET @loss_price = (SELECT p.reference_price FROM `product` p
    WHERE p.deleted = 0 AND p.id = @loss_product_id);
SET @profit_price = (SELECT p.reference_price FROM `product` p
    WHERE p.deleted = 0 AND p.id = @profit_product_id);

-- 4.1 待审核：门店抽盘两行，一行盘盈一行盘亏，审核前库存不动
--     这张单故意留在待审核，账面是 4.2 改账前的快照；在界面上审核它时会看到
--     差异按实时库存重算（原来的盘盈行变盘亏、盘亏行变无差异），正是三期要的行为
INSERT IGNORE INTO `wms_stocktake_order`
    (`stocktake_no`, `warehouse_id`, `store_id`, `stocktake_type`, `source_type`, `total_items`, `diff_items`,
     `profit_amount`, `loss_amount`, `diff_amount`, `check_date`, `effective_time`, `status`,
     `operator_id`, `operator_name`, `audit_id`, `audit_name`, `audit_time`, `audit_remark`, `remark`,
     `create_time`, `update_time`, `deleted`)
SELECT 'PDDEMO20261121001', @demo_warehouse_id, @demo_store_id, '1', 'store_submit', 2, 2,
       ROUND(IFNULL(@profit_price, 0) * 1.00, 2), ROUND(IFNULL(@loss_price, 0) * 1.00, 2),
       ROUND(IFNULL(@profit_price, 0) * 1.00, 2) - ROUND(IFNULL(@loss_price, 0) * 1.00, 2),
       CURDATE(), NULL, '0',
       @demo_store_account_id, @demo_store_account_name, NULL, NULL, NULL, '',
       '货架抽检，陈列与账存有出入', NOW(), NOW(), 0
FROM DUAL WHERE @demo_warehouse_id IS NOT NULL AND @loss_product_id IS NOT NULL AND @profit_product_id IS NOT NULL;

INSERT IGNORE INTO `wms_stocktake_item`
    (`stocktake_id`, `product_id`, `product_code`, `product_name`, `specification`, `unit`,
     `book_qty`, `actual_qty`, `diff_qty`, `unit_price`, `diff_amount`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT o.id, v.product_id, IFNULL(v.product_code, ''), IFNULL(v.product_name, ''), IFNULL(v.specification, ''), IFNULL(v.unit, ''),
       @profit_book_qty, @profit_book_qty + 1.00, 1.00, @profit_price, ROUND(IFNULL(@profit_price, 0) * 1.00, 2),
       '', NOW(), NOW(), 0
FROM `wms_stocktake_order` o
JOIN `wms_inventory` v ON v.deleted = 0 AND v.warehouse_id = @demo_warehouse_id AND v.product_id = @profit_product_id
WHERE o.deleted = 0 AND o.`stocktake_no` = 'PDDEMO20261121001'
  AND NOT EXISTS (SELECT 1 FROM `wms_stocktake_item` i WHERE i.deleted = 0 AND i.stocktake_id = o.id AND i.product_id = @profit_product_id);

INSERT IGNORE INTO `wms_stocktake_item`
    (`stocktake_id`, `product_id`, `product_code`, `product_name`, `specification`, `unit`,
     `book_qty`, `actual_qty`, `diff_qty`, `unit_price`, `diff_amount`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT o.id, v.product_id, IFNULL(v.product_code, ''), IFNULL(v.product_name, ''), IFNULL(v.specification, ''), IFNULL(v.unit, ''),
       @loss_book_qty, @loss_book_qty - 1.00, -1.00, @loss_price, -ROUND(IFNULL(@loss_price, 0) * 1.00, 2),
       '', NOW(), NOW(), 0
FROM `wms_stocktake_order` o
JOIN `wms_inventory` v ON v.deleted = 0 AND v.warehouse_id = @demo_warehouse_id AND v.product_id = @loss_product_id
WHERE o.deleted = 0 AND o.`stocktake_no` = 'PDDEMO20261121001'
  AND NOT EXISTS (SELECT 1 FROM `wms_stocktake_item` i WHERE i.deleted = 0 AND i.stocktake_id = o.id AND i.product_id = @loss_product_id);

-- 4.2 已生效：门店抽盘、总部审核通过，盘盈 +2 盘亏 -1，同步改库存并补流水
INSERT IGNORE INTO `wms_stocktake_order`
    (`stocktake_no`, `warehouse_id`, `store_id`, `stocktake_type`, `source_type`, `total_items`, `diff_items`,
     `profit_amount`, `loss_amount`, `diff_amount`, `check_date`, `effective_time`, `status`,
     `operator_id`, `operator_name`, `audit_id`, `audit_name`, `audit_time`, `audit_remark`, `remark`,
     `create_time`, `update_time`, `deleted`)
SELECT 'PDDEMO20261121002', @demo_warehouse_id, @demo_store_id, '1', 'store_submit', 2, 2,
       ROUND(IFNULL(@profit_price, 0) * 2.00, 2), ROUND(IFNULL(@loss_price, 0) * 1.00, 2),
       ROUND(IFNULL(@profit_price, 0) * 2.00, 2) - ROUND(IFNULL(@loss_price, 0) * 1.00, 2),
       CURDATE(), NOW(), '1',
       @demo_store_account_id, @demo_store_account_name, @demo_admin_id, @demo_admin_name, NOW(), '',
       '月度抽盘差异已调账', NOW(), NOW(), 0
FROM DUAL WHERE @demo_warehouse_id IS NOT NULL AND @loss_product_id IS NOT NULL AND @profit_product_id IS NOT NULL;

-- 明细的账面数量取改账前的库存行数量，所以三条改账语句都要排在库存更新之前
INSERT IGNORE INTO `wms_stocktake_item`
    (`stocktake_id`, `product_id`, `product_code`, `product_name`, `specification`, `unit`,
     `book_qty`, `actual_qty`, `diff_qty`, `unit_price`, `diff_amount`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT o.id, v.product_id, IFNULL(v.product_code, ''), IFNULL(v.product_name, ''), IFNULL(v.specification, ''), IFNULL(v.unit, ''),
       @profit_book_qty, @profit_book_qty + 2.00, 2.00, @profit_price, ROUND(IFNULL(@profit_price, 0) * 2.00, 2),
       '', NOW(), NOW(), 0
FROM `wms_stocktake_order` o
JOIN `wms_inventory` v ON v.deleted = 0 AND v.warehouse_id = @demo_warehouse_id AND v.product_id = @profit_product_id
WHERE o.deleted = 0 AND o.`stocktake_no` = 'PDDEMO20261121002'
  AND NOT EXISTS (SELECT 1 FROM `wms_inventory_log` l WHERE l.deleted = 0 AND l.source_type = 'wms_stocktake_order'
                                                    AND l.source_no = 'PDDEMO20261121002')
  AND NOT EXISTS (SELECT 1 FROM `wms_stocktake_item` i WHERE i.deleted = 0 AND i.stocktake_id = o.id AND i.product_id = @profit_product_id);

INSERT IGNORE INTO `wms_stocktake_item`
    (`stocktake_id`, `product_id`, `product_code`, `product_name`, `specification`, `unit`,
     `book_qty`, `actual_qty`, `diff_qty`, `unit_price`, `diff_amount`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT o.id, v.product_id, IFNULL(v.product_code, ''), IFNULL(v.product_name, ''), IFNULL(v.specification, ''), IFNULL(v.unit, ''),
       @loss_book_qty, @loss_book_qty - 1.00, -1.00, @loss_price, -ROUND(IFNULL(@loss_price, 0) * 1.00, 2),
       '', NOW(), NOW(), 0
FROM `wms_stocktake_order` o
JOIN `wms_inventory` v ON v.deleted = 0 AND v.warehouse_id = @demo_warehouse_id AND v.product_id = @loss_product_id
WHERE o.deleted = 0 AND o.`stocktake_no` = 'PDDEMO20261121002'
  AND NOT EXISTS (SELECT 1 FROM `wms_inventory_log` l WHERE l.deleted = 0 AND l.source_type = 'wms_stocktake_order'
                                                    AND l.source_no = 'PDDEMO20261121002')
  AND NOT EXISTS (SELECT 1 FROM `wms_stocktake_item` i WHERE i.deleted = 0 AND i.stocktake_id = o.id AND i.product_id = @loss_product_id);

-- 盘盈入库流水（change_type = 3）：库存行数量 +2
INSERT IGNORE INTO `wms_inventory_log`
    (`warehouse_id`, `store_id`, `product_id`, `product_code`, `product_name`, `unit`,
     `change_type`, `change_qty`, `before_qty`, `after_qty`, `source_type`, `source_id`, `source_no`,
     `operator_id`, `operator_name`, `operate_time`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT v.warehouse_id, v.store_id, v.product_id, IFNULL(v.product_code, ''), IFNULL(v.product_name, ''), IFNULL(v.unit, ''),
       '3', 2.00, @profit_book_qty, @profit_book_qty + 2.00, 'wms_stocktake_order', o.id, o.stocktake_no,
       @demo_admin_id, @demo_admin_name, o.effective_time, '盘盈入库', NOW(), NOW(), 0
FROM `wms_stocktake_order` o
JOIN `wms_inventory` v ON v.deleted = 0 AND v.warehouse_id = @demo_warehouse_id AND v.product_id = @profit_product_id
WHERE o.deleted = 0 AND o.`stocktake_no` = 'PDDEMO20261121002' AND @profit_book_qty IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM `wms_inventory_log` l WHERE l.deleted = 0 AND l.source_type = 'wms_stocktake_order'
                                                    AND l.source_no = 'PDDEMO20261121002' AND l.product_id = @profit_product_id);

UPDATE `wms_inventory` v
SET v.quantity = @profit_book_qty + 2.00, v.version = v.version + 1, v.update_time = NOW()
WHERE v.deleted = 0 AND v.warehouse_id = @demo_warehouse_id AND v.product_id = @profit_product_id
  AND @profit_book_qty IS NOT NULL
  AND EXISTS (SELECT 1 FROM `wms_inventory_log` l WHERE l.deleted = 0 AND l.source_type = 'wms_stocktake_order'
                                                    AND l.source_no = 'PDDEMO20261121002' AND l.product_id = @profit_product_id)
  AND v.quantity = @profit_book_qty;

-- 盘亏出库流水（change_type = 8）：库存行数量 -1，与上面同一条不变量
INSERT IGNORE INTO `wms_inventory_log`
    (`warehouse_id`, `store_id`, `product_id`, `product_code`, `product_name`, `unit`,
     `change_type`, `change_qty`, `before_qty`, `after_qty`, `source_type`, `source_id`, `source_no`,
     `operator_id`, `operator_name`, `operate_time`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT v.warehouse_id, v.store_id, v.product_id, IFNULL(v.product_code, ''), IFNULL(v.product_name, ''), IFNULL(v.unit, ''),
       '8', -1.00, @loss_book_qty, @loss_book_qty - 1.00, 'wms_stocktake_order', o.id, o.stocktake_no,
       @demo_admin_id, @demo_admin_name, o.effective_time, '盘亏出库', NOW(), NOW(), 0
FROM `wms_stocktake_order` o
JOIN `wms_inventory` v ON v.deleted = 0 AND v.warehouse_id = @demo_warehouse_id AND v.product_id = @loss_product_id
WHERE o.deleted = 0 AND o.`stocktake_no` = 'PDDEMO20261121002' AND @loss_book_qty IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM `wms_inventory_log` l WHERE l.deleted = 0 AND l.source_type = 'wms_stocktake_order'
                                                    AND l.source_no = 'PDDEMO20261121002' AND l.product_id = @loss_product_id);

UPDATE `wms_inventory` v
SET v.quantity = @loss_book_qty - 1.00, v.version = v.version + 1, v.update_time = NOW()
WHERE v.deleted = 0 AND v.warehouse_id = @demo_warehouse_id AND v.product_id = @loss_product_id
  AND @loss_book_qty IS NOT NULL
  AND EXISTS (SELECT 1 FROM `wms_inventory_log` l WHERE l.deleted = 0 AND l.source_type = 'wms_stocktake_order'
                                                    AND l.source_no = 'PDDEMO20261121002' AND l.product_id = @loss_product_id)
  AND v.quantity = @loss_book_qty;

-- 4.3 已驳回：门店抽盘 1 行，总部驳回并留审核意见，库存不动
INSERT IGNORE INTO `wms_stocktake_order`
    (`stocktake_no`, `warehouse_id`, `store_id`, `stocktake_type`, `source_type`, `total_items`, `diff_items`,
     `profit_amount`, `loss_amount`, `diff_amount`, `check_date`, `effective_time`, `status`,
     `operator_id`, `operator_name`, `audit_id`, `audit_name`, `audit_time`, `audit_remark`, `remark`,
     `create_time`, `update_time`, `deleted`)
SELECT 'PDDEMO20261121003', @demo_warehouse_id, @demo_store_id, '1', 'store_submit', 1, 1,
       0.00, ROUND(IFNULL(@loss_price, 0) * 1.00, 2), -ROUND(IFNULL(@loss_price, 0) * 1.00, 2),
       CURDATE(), NULL, '2',
       @demo_store_account_id, @demo_store_account_name, @demo_admin_id, @demo_admin_name, NOW(),
       '实盘数量与出入库单不符，请复核后重新发起', '差异原因待查', NOW(), NOW(), 0
FROM DUAL WHERE @demo_warehouse_id IS NOT NULL AND @loss_product_id IS NOT NULL;

INSERT IGNORE INTO `wms_stocktake_item`
    (`stocktake_id`, `product_id`, `product_code`, `product_name`, `specification`, `unit`,
     `book_qty`, `actual_qty`, `diff_qty`, `unit_price`, `diff_amount`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT o.id, v.product_id, IFNULL(v.product_code, ''), IFNULL(v.product_name, ''), IFNULL(v.specification, ''), IFNULL(v.unit, ''),
       @loss_book_qty, @loss_book_qty - 1.00, -1.00, @loss_price, -ROUND(IFNULL(@loss_price, 0) * 1.00, 2),
       '待复核', NOW(), NOW(), 0
FROM `wms_stocktake_order` o
JOIN `wms_inventory` v ON v.deleted = 0 AND v.warehouse_id = @demo_warehouse_id AND v.product_id = @loss_product_id
WHERE o.deleted = 0 AND o.`stocktake_no` = 'PDDEMO20261121003'
  AND NOT EXISTS (SELECT 1 FROM `wms_stocktake_item` i WHERE i.deleted = 0 AND i.stocktake_id = o.id AND i.product_id = @loss_product_id);

-- 4.4 已作废：总部代登记后作废，未产生库存变动
INSERT IGNORE INTO `wms_stocktake_order`
    (`stocktake_no`, `warehouse_id`, `store_id`, `stocktake_type`, `source_type`, `total_items`, `diff_items`,
     `profit_amount`, `loss_amount`, `diff_amount`, `check_date`, `effective_time`, `status`,
     `operator_id`, `operator_name`, `audit_id`, `audit_name`, `audit_time`, `audit_remark`, `remark`,
     `create_time`, `update_time`, `deleted`)
SELECT 'PDDEMO20261121004', @demo_warehouse_id, @demo_store_id, '1', 'manual', 1, 1,
       ROUND(IFNULL(@profit_price, 0) * 1.00, 2), 0.00, ROUND(IFNULL(@profit_price, 0) * 1.00, 2),
       CURDATE(), NULL, '3',
       @demo_admin_id, @demo_admin_name, NULL, NULL, NULL, '', '重复登记，作废处理', NOW(), NOW(), 0
FROM DUAL WHERE @demo_warehouse_id IS NOT NULL AND @profit_product_id IS NOT NULL;

INSERT IGNORE INTO `wms_stocktake_item`
    (`stocktake_id`, `product_id`, `product_code`, `product_name`, `specification`, `unit`,
     `book_qty`, `actual_qty`, `diff_qty`, `unit_price`, `diff_amount`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT o.id, v.product_id, IFNULL(v.product_code, ''), IFNULL(v.product_name, ''), IFNULL(v.specification, ''), IFNULL(v.unit, ''),
       @profit_book_qty, @profit_book_qty + 1.00, 1.00, @profit_price, ROUND(IFNULL(@profit_price, 0) * 1.00, 2),
       '', NOW(), NOW(), 0
FROM `wms_stocktake_order` o
JOIN `wms_inventory` v ON v.deleted = 0 AND v.warehouse_id = @demo_warehouse_id AND v.product_id = @profit_product_id
WHERE o.deleted = 0 AND o.`stocktake_no` = 'PDDEMO20261121004'
  AND NOT EXISTS (SELECT 1 FROM `wms_stocktake_item` i WHERE i.deleted = 0 AND i.stocktake_id = o.id AND i.product_id = @profit_product_id);

-- 演示数据自检：0 条不是失败，只说明库里没有在库商品或同仓可用商品不足 2 个，
-- 盘点功能本身不依赖这几张单，可在界面上自行发起
SELECT (SELECT COUNT(*) FROM `wms_stocktake_order` WHERE deleted = 0 AND `stocktake_no` LIKE 'PDDEMO%') AS demo_orders,
       (SELECT COUNT(*) FROM `wms_inventory_log` WHERE deleted = 0 AND source_type = 'wms_stocktake_order') AS stocktake_logs,
       IF(@demo_store_id IS NULL,
          'SKIPPED：wms_inventory 没有 quantity>0 的在库行，演示单不生成（功能不受影响）',
          IF(@profit_product_id IS NULL OR @loss_product_id IS NULL,
             'PARTIAL：仓内可用商品不足 2 个（含 quantity>=2 的盘亏样本），部分演示单未生成',
             'OK：4 张演示单齐了（待审核 1、已生效 1、已驳回 1、已作废 1），已生效单应有 2 条流水')) AS demo_status;

-- 已生效演示单的库存行必须已被改到实盘数量，两列不等说明第 4.2 节只跑了一半
SELECT o.stocktake_no, i.product_id, i.actual_qty, v.quantity,
       IF(v.quantity <=> i.actual_qty, 'OK', 'CHECK：库存行未与实盘对齐，重跑第 4.2 节的库存 UPDATE') AS check_status
FROM `wms_stocktake_order` o
JOIN `wms_stocktake_item` i ON i.deleted = 0 AND i.stocktake_id = o.id
JOIN `wms_inventory` v ON v.deleted = 0 AND v.warehouse_id = o.warehouse_id AND v.product_id = i.product_id
WHERE o.deleted = 0 AND o.`stocktake_no` = 'PDDEMO20261121002';

-- ------------------------------------------------------------
-- 5) 校验（执行后手工核对，注释状态）
-- ------------------------------------------------------------
-- SELECT `status`, COUNT(*) AS cnt FROM `wms_stocktake_order` WHERE deleted = 0 GROUP BY `status`;
-- SELECT o.stocktake_no, o.stocktake_type, o.`status`, o.store_id, o.total_items, o.diff_items,
--        o.profit_amount, o.loss_amount, o.diff_amount,
--        i.product_name, i.book_qty, i.actual_qty, i.diff_qty, i.unit_price, i.diff_amount AS item_diff
-- FROM `wms_stocktake_order` o
-- LEFT JOIN `wms_stocktake_item` i ON i.deleted = 0 AND i.stocktake_id = o.id
-- WHERE o.deleted = 0 AND o.stocktake_no LIKE 'PDDEMO%' ORDER BY o.id, i.product_id;
-- 表头差异项数与明细差异行数必须一致
-- SELECT o.stocktake_no, o.diff_items, COUNT(i.id) AS item_diff_rows
-- FROM `wms_stocktake_order` o
-- JOIN `wms_stocktake_item` i ON i.deleted = 0 AND i.stocktake_id = o.id AND i.diff_qty <> 0
-- WHERE o.deleted = 0 AND o.`status` = '1'
-- GROUP BY o.stocktake_no, o.diff_items HAVING o.diff_items <> COUNT(i.id);
-- 已生效的盘点单必须有对应流水，否则说明改账与状态推进未同事务
-- SELECT COUNT(*) AS stocktake_without_log FROM `wms_stocktake_order` o
-- WHERE o.deleted = 0 AND o.`status` = '1' AND o.diff_items > 0
--   AND NOT EXISTS (SELECT 1 FROM `wms_inventory_log` l
--                   WHERE l.deleted = 0 AND l.source_type = 'wms_stocktake_order' AND l.source_id = o.id);
-- 无差异的明细行不应产生流水
-- SELECT COUNT(*) AS zero_diff_with_log FROM `wms_stocktake_item` i
-- JOIN `wms_stocktake_order` o ON o.deleted = 0 AND o.id = i.stocktake_id AND o.`status` = '1'
-- JOIN `wms_inventory_log` l ON l.deleted = 0 AND l.source_type = 'wms_stocktake_order'
--   AND l.source_id = o.id AND l.product_id = i.product_id
-- WHERE i.deleted = 0 AND i.diff_qty = 0;
-- 账实核对：流水累计应等于库存行数量（与一期脚本同一条）
-- SELECT v.warehouse_id, v.product_id, v.quantity, IFNULL(SUM(l.change_qty), 0) AS log_sum
-- FROM `wms_inventory` v
-- LEFT JOIN `wms_inventory_log` l ON l.deleted = 0 AND l.warehouse_id = v.warehouse_id AND l.product_id = v.product_id
-- WHERE v.deleted = 0
-- GROUP BY v.warehouse_id, v.product_id, v.quantity
-- HAVING v.quantity <> IFNULL(SUM(l.change_qty), 0);
