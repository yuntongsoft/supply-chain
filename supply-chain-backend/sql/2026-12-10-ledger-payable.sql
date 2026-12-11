-- ============================================================
-- 十期 往来台账：ledger_entry（钱的流水）+ finance_bill/finance_bill_item（发票与付款登记）
--            + supplier.payment_term_days（账期）+ 财务菜单 + 存量单据回填
--   1) ledger_entry 复制 wms_inventory_log 的四个已验证件：source_type/source_id 反查、
--      biz_date + period_key 期间、idempotency_key 幂等、reverse_of 冲销指向；
--      表是 append-only，作废只写反向行，不改历史行
--   2) amount 带符号：增应付为正（下单承诺、收货），冲减为负（退供、折让赔款、反向行）；
--      「Σ 全部行」不是应付余额，四个投影各自求和，口径逐列写在本表注释与 database-design.md
--   3) 收货入账口径 = Σ(实收 − 破损) × 采购单价，与门店仓入库量同源；
--      破损/赔款不藏在差额里，由已结案异常单的 refund_amount + compensation_amount 生成折让行
--   4) due_date 只落收货行，取写入时 supplier.payment_term_days 的快照，
--      账龄因此除「账龄区间」外还能出「逾期」，且不引入行级核销引擎
--   5) 发票/付款是一张结算单（bill_type 分 1/2），确认后按明细行各写一条台账行，
--      三单匹配因此能在 order_item 行级对齐四个投影
--   6) 不含税额拆分（含税口径）、不含科目与凭证、不含关账锁期：period_key 只用于分组
-- 脚本幂等：建表 IF NOT EXISTS，加列查 information_schema，菜单按 menu_code 定位，
--          回填靠 uk_ledger_idempotency 重跑不重复插
-- ============================================================

SET NAMES utf8mb4;

-- ------------------------------------------------------------
-- 0) 依赖自检：只报状态不中断
-- ------------------------------------------------------------
SELECT dependency, status FROM (
    SELECT 1 AS ord, '采购、收货、退供与供应商表' AS dependency,
           IF((SELECT COUNT(*) FROM information_schema.TABLES
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME IN ('purchase_order', 'purchase_order_item', 'purchase_order_abnormal',
                                     'receiving_record', 'receiving_item', 'wms_outbound_order',
                                     'wms_outbound_item', 'supplier', 'sys_menu', 'sys_role_menu')) = 10,
              'OK', 'MISSING：先执行 supply_chain.sql 基线与 2026-11-18/19 期次脚本') AS status
    UNION ALL
    SELECT 2, '采购单审核列 audit_time/operator_id（下单行的归期与操作人来源）',
           IF((SELECT COUNT(*) FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_order'
                  AND COLUMN_NAME IN ('audit_time', 'audit_id', 'audit_name', 'operator_id', 'operator_name')) = 5,
              'OK', 'MISSING：先执行 2026-12-08-direct-purchase.sql')
    UNION ALL
    SELECT 3, '异常单结案列 abnormal_status/resolve_time/refund_amount/compensation_amount',
           IF((SELECT COUNT(*) FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_order_abnormal'
                  AND COLUMN_NAME IN ('abnormal_status', 'resolve_time', 'refund_amount', 'compensation_amount')) = 4,
              'OK', 'MISSING：折让行无法回填，先导入基线 supply_chain.sql')
    UNION ALL
    SELECT 4, '精度口径已收敛（purchase_order_item.unit_price 应为 decimal(12,4)）',
           IF(EXISTS(SELECT 1 FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_order_item'
                  AND COLUMN_NAME = 'unit_price' AND COLUMN_TYPE = 'decimal(12,4)'),
              'OK', 'MISSING：先执行 2026-12-09-money-precision.sql，否则单价仍按 2 位存')
    UNION ALL
    SELECT 5, 'sys_menu 的 menu_code 唯一索引（幂等种子依赖它）',
           IF(EXISTS(SELECT 1 FROM information_schema.STATISTICS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_menu'
                  AND INDEX_NAME = 'uk_menu_code'),
              'OK', 'MISSING：先执行 2026-11-05-rbac-index-password.sql')
    UNION ALL
    SELECT 6, '一级目录现状（purchase/basic/report/system 应为 4 个）',
           IF((SELECT COUNT(*) FROM `sys_menu`
                WHERE `menu_type` = 'directory' AND `parent_id` = 0 AND deleted = 0) >= 4,
              'OK', 'CHECK：目录数偏少，先确认基线菜单是否被清理')
    UNION ALL
    SELECT 7, '角色 1 与 2（超级管理员 / 采购运营）',
           IF((SELECT COUNT(*) FROM sys_role WHERE id IN (1, 2) AND deleted = 0) = 2,
              'OK', 'MISSING：第 4 节的角色授权不会生效')
    UNION ALL
    SELECT 8, '财务菜单是否被逻辑删除（menu_code 以 finance 开头）',
           IF(EXISTS(SELECT 1 FROM sys_menu WHERE deleted = 1 AND menu_code LIKE 'finance%'),
              'EXISTS：uk_menu_code 会吞掉重建，第 3 节已就地复活', '无')
    UNION ALL
    SELECT 9, '待回填存量（活跃采购单 / 已收货明细 / 退供明细 / 已结案赔款）',
           (SELECT CONCAT(COUNT(*), ' / ',
                   (SELECT COUNT(*) FROM receiving_item ri
                      JOIN receiving_record rr ON rr.id = ri.receiving_id AND rr.deleted = 0
                     WHERE ri.deleted = 0 AND rr.status IN ('1', '2', '3') AND rr.abnormal_placeholder = 0), ' / ',
                   (SELECT COUNT(*) FROM wms_outbound_item oi
                      JOIN wms_outbound_order o ON o.id = oi.outbound_id AND o.deleted = 0
                     WHERE oi.deleted = 0 AND o.status = '1' AND o.outbound_type = '1'), ' / ',
                   (SELECT COUNT(*) FROM purchase_order_abnormal
                     WHERE deleted = 0 AND abnormal_status = '2'
                       AND IFNULL(refund_amount, 0) + IFNULL(compensation_amount, 0) > 0))
           FROM purchase_order WHERE deleted = 0 AND IFNULL(status, '0') NOT IN ('9', '10', '11'))
) d ORDER BY ord;

-- ------------------------------------------------------------
-- 1) 表结构
-- ------------------------------------------------------------
-- 往来流水：与 wms_inventory_log 同构，是「钱」的唯一台账
CREATE TABLE IF NOT EXISTS `ledger_entry` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '台账流水ID',
  `party_type` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL DEFAULT 'supplier' COMMENT '往来单位类型：supplier-供应商（客户/门店流水本期不进本表）',
  `party_id` bigint NOT NULL COMMENT '往来单位ID（供应商ID）',
  `party_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '往来单位名称快照',
  `entry_type` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '分录类型：1-采购下单(承诺) 2-采购收货(应付发生) 3-采购退供(冲减) 4-折让赔款(冲减) 5-发票登记 6-付款登记 7-下单作废回滚 8-收货作废回滚 9-退供作废回滚 10-结算单作废回滚；7-10 是 1-6 的反向行，amount 取反',
  `amount` decimal(14, 2) NOT NULL DEFAULT 0.00 COMMENT '带符号金额：增应付为正、冲减与反向行为负。下单承诺=Σ(1+7)；应付发生额=Σ(2+3+4+8+9)；已开票=Σ(5)+Σ(10 中冲发票的行)；已付款=Σ(6)+Σ(10 中冲付款的行)；未开票=应付发生额−已开票；未付=应付发生额−已付款；Σ 全部行不是余额',
  `biz_date` date NOT NULL COMMENT '业务日期（归期依据）：下单取审核通过日、收货取收货日、退供取出库日、折让取结案日、结算单取开票日/付款日；不用 create_time/update_time',
  `period_key` char(6) GENERATED ALWAYS AS (DATE_FORMAT(`biz_date`, '%Y%m')) STORED COMMENT '期间键 yyyyMM，由 biz_date 派生，只用于分组不用于锁期',
  `due_date` date NULL DEFAULT NULL COMMENT '应付到期日：仅收货行写入，= biz_date + 写入时的 supplier.payment_term_days 快照；后续改账期不回溯历史行',
  `order_id` bigint NULL DEFAULT NULL COMMENT '采购单ID，三单匹配的单据维度',
  `order_item_id` bigint NULL DEFAULT NULL COMMENT '采购单明细ID，三单匹配的行级粒度；结算单与折让按行核销时必填，单据级分录可为空',
  `product_id` bigint NULL DEFAULT NULL COMMENT '商品ID，对账单按行展示与差异定位用',
  `source_type` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '来源单据类型：purchase_order_item/receiving_item/wms_outbound_item/purchase_order_abnormal/finance_bill_item；init-存量回填标记写在 remark',
  `source_id` bigint NOT NULL COMMENT '来源单据行ID，与 source_type 一起定位产生本行的那一行',
  `source_no` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '来源单据编号快照（采购单号/出库单号/结算单号）',
  `reverse_of` bigint NULL DEFAULT NULL COMMENT '冲销指向：反向行记录被它冲掉的原行ID；正向行为空',
  `event_time` datetime NULL DEFAULT NULL COMMENT '事件时间（审核/收货/出库/确认的实际时刻），与 biz_date 配对，不参与归期分桶',
  `operator_id` bigint NULL DEFAULT NULL COMMENT '操作人ID',
  `operator_name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '操作人名称快照',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '备注',
  `idempotency_key` varchar(120) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '幂等键：{entry_type}:{source_type}:{source_id}，同一来源行同一分录类型只落一次；回填与业务写入共用同一套键，重跑不重复插',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（录入日，不作归期）',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除：本表 append-only，作废写反向行而非删除或改行',
  PRIMARY KEY (`id`) USING BTREE,
  -- 纯唯一、不带 deleted 表达式：删行也应当挡住，否则重跑回填会插出第二份
  UNIQUE INDEX `uk_ledger_idempotency` (`idempotency_key` ASC) USING BTREE,
  INDEX `idx_ledger_party` (`party_type` ASC, `party_id` ASC, `biz_date` ASC) USING BTREE,
  INDEX `idx_ledger_order` (`order_id` ASC, `order_item_id` ASC) USING BTREE,
  INDEX `idx_ledger_source` (`source_type` ASC, `source_id` ASC) USING BTREE,
  INDEX `idx_ledger_period` (`period_key` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '往来台账流水表（应付方向，append-only）';

-- 结算单：发票与付款共用一表，bill_type 分流，审核/作废/附件链只写一遍
-- uk_invoice_no 的第二段是表达式：只有未删除的待审核/已确认发票行取 0，其余行取 NULL，
-- NULL 不参与唯一判定，所以付款行、驳回与作废的旧发票都不占号，同一张票只能有一份有效登记
CREATE TABLE IF NOT EXISTS `finance_bill` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '结算单ID',
  `bill_no` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '结算单号：发票 FB、付款 PA 前缀，服务端生成',
  `bill_type` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '结算类型：1-发票登记 2-付款登记；确认后分别写 ledger_entry 的 5/6 分录',
  `supplier_id` bigint NOT NULL COMMENT '供应商ID',
  `supplier_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '供应商名称快照',
  `bill_date` date NOT NULL COMMENT '票据日期：开票日或付款日，是台账行的 biz_date',
  `invoice_no` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '发票号码（付款单为空）；不拆税额，登记含税口径；同一号码只允许一条待审核/已确认登记（uk_invoice_no）',
  `amount` decimal(14, 2) NOT NULL DEFAULT 0.00 COMMENT '价税合计或实付金额（含税），须等于明细行合计；服务端按明细求和写入，不接受前端直填',
  `status` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL DEFAULT '0' COMMENT '状态：0-待审核 1-已确认 2-已驳回 3-已作废；仅 1 写台账，3 由已确认单写反向行',
  `operator_id` bigint NULL DEFAULT NULL COMMENT '发起人ID',
  `operator_name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '发起人名称',
  `audit_id` bigint NULL DEFAULT NULL COMMENT '审核人ID',
  `audit_name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '审核人名称',
  `audit_time` datetime NULL DEFAULT NULL COMMENT '审核时间（台账行的 event_time）',
  `audit_remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '审核意见（驳回时必填）',
  `void_time` datetime NULL DEFAULT NULL COMMENT '作废时间',
  `attachment_file_ids` varchar(2000) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '附件文件ID（JSON 数组，指向 file_upload_info）：发票照片、付款凭证',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '备注',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_bill_no` (`bill_no` ASC, (IF(`deleted` = 0, 0, NULL))) USING BTREE,
  UNIQUE INDEX `uk_invoice_no` (`invoice_no`, (IF(`deleted` = 0 AND `bill_type` = '1' AND `status` IN ('0', '1'), 0, NULL))) USING BTREE,
  INDEX `idx_bill_supplier` (`supplier_id` ASC, `bill_date` ASC) USING BTREE,
  INDEX `idx_bill_type_status` (`bill_type` ASC, `status` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '结算单表（发票/付款登记）';

CREATE TABLE IF NOT EXISTS `finance_bill_item` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '结算明细ID',
  `bill_id` bigint NOT NULL COMMENT '结算单ID',
  `order_id` bigint NULL DEFAULT NULL COMMENT '采购单ID：挂单登记时写入，用于三单匹配；不挂单整单核销时为空',
  `order_item_id` bigint NULL DEFAULT NULL COMMENT '采购单明细ID：行级核销键，与 ledger_entry.order_item_id 同粒度',
  `product_id` bigint NULL DEFAULT NULL COMMENT '商品ID快照',
  `product_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '商品名称快照',
  `quantity` decimal(10, 2) NULL DEFAULT NULL COMMENT '本次开票/付款涉及数量，可空（按金额登记时不填）',
  `amount` decimal(14, 2) NOT NULL DEFAULT 0.00 COMMENT '本行含税金额，正数；合计等于 finance_bill.amount',
  `ledger_id` bigint NULL DEFAULT NULL COMMENT '确认后写入的 ledger_entry 行ID；作废据此定位并写反向行，未确认为空',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '备注',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_bill_item` (`bill_id` ASC) USING BTREE,
  INDEX `idx_bill_item_order` (`order_id` ASC, `order_item_id` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '结算明细表';

-- ------------------------------------------------------------
-- 2) 供应商账期：到期日在写入台账行时快照，改账期不影响已入账的到期日
-- ------------------------------------------------------------
SET @supplier_tbl = (SELECT COUNT(*) FROM information_schema.TABLES
                     WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'supplier');
SET @ddl = IF(@supplier_tbl = 0,
    'SELECT ''SKIP：supplier 表不存在，先导入基线 supply_chain.sql'' AS skip_note',
    IF((SELECT COUNT(*) FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'supplier'
           AND COLUMN_NAME = 'payment_term_days') = 0,
      'ALTER TABLE `supplier` ADD COLUMN `payment_term_days` int NOT NULL DEFAULT 30 COMMENT ''结算账期（天）：0-现结；收货行到期日 = 业务日期 + 该天数，写入时快照''',
      'SELECT ''SKIP：supplier.payment_term_days 已存在'' AS skip_note'));
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ------------------------------------------------------------
-- 3) 菜单：财务管理目录 → 应付台账 / 结算登记 / 供应商对账单，加四个动作码
--    目录主键交给自增，只按 menu_code 定位，不写死 sys_menu 主键
-- ------------------------------------------------------------
UPDATE `sys_menu` SET deleted = 0, status = '0', update_time = NOW()
WHERE `menu_code` IN ('finance', 'finance_payable', 'finance_bill', 'finance_statement',
                      'finance_bill_create', 'finance_bill_audit', 'finance_bill_cancel',
                      'finance_statement_export') AND deleted = 1;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
VALUES (0, '财务管理', 'finance', 'directory', NULL, 'Money', '/finance', '', 'finance:view', 5, '0', '0',
        '财务管理（应付台账/结算登记/对账单）', NOW(), NOW(), 0);

SET @finance_dir_id = (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'finance' AND deleted = 0 LIMIT 1);

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @finance_dir_id, '应付台账', 'finance_payable', 'menu', NULL, 'Tickets', '/finance/payable',
       'finance/payable/index', 'finance:payable:view', 1, '0', '0', '往来流水、应付余额与账龄', NOW(), NOW(), 0
FROM DUAL WHERE @finance_dir_id IS NOT NULL;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @finance_dir_id, '结算登记', 'finance_bill', 'menu', NULL, 'Wallet', '/finance/bill',
       'finance/bill/index', 'finance:bill:view', 2, '0', '0', '发票登记与付款登记，审核后写往来台账', NOW(), NOW(), 0
FROM DUAL WHERE @finance_dir_id IS NOT NULL;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @finance_dir_id, '供应商对账单', 'finance_statement', 'menu', NULL, 'Document', '/finance/statement',
       'finance/statement/index', 'finance:statement:view', 3, '0', '0', '下单/收货/开票/付款四投影差额与导出', NOW(), NOW(), 0
FROM DUAL WHERE @finance_dir_id IS NOT NULL;

-- 动作码：uk_menu_code 不含 deleted，先复活再插，否则被逻辑删除的旧行会吞掉新增
UPDATE `sys_menu`
SET parent_id = IFNULL(@finance_dir_id, parent_id), menu_type = 'button', visible = '1',
    status = '0', deleted = 0, update_time = NOW()
WHERE `menu_code` IN ('finance_bill_create', 'finance_bill_audit', 'finance_bill_cancel',
                      'finance_statement_export');

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @finance_dir_id, '新建结算单', 'finance_bill_create', 'button', NULL, NULL, NULL, NULL,
       'finance:bill:create', 10, '1', '0', '结算登记-新建发票/付款单', NOW(), NOW(), 0
FROM DUAL WHERE @finance_dir_id IS NOT NULL;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @finance_dir_id, '审核结算单', 'finance_bill_audit', 'button', NULL, NULL, NULL, NULL,
       'finance:bill:audit', 20, '1', '0', '结算登记-确认或驳回，确认才写台账', NOW(), NOW(), 0
FROM DUAL WHERE @finance_dir_id IS NOT NULL;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @finance_dir_id, '作废结算单', 'finance_bill_cancel', 'button', NULL, NULL, NULL, NULL,
       'finance:bill:cancel', 30, '1', '0', '结算登记-作废并写反向行', NOW(), NOW(), 0
FROM DUAL WHERE @finance_dir_id IS NOT NULL;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @finance_dir_id, '导出对账单', 'finance_statement_export', 'button', NULL, NULL, NULL, NULL,
       'finance:statement:export', 40, '1', '0', '供应商对账单-导出', NOW(), NOW(), 0
FROM DUAL WHERE @finance_dir_id IS NOT NULL;

-- 页面权限码与路径以本脚本为准，重复执行时对齐而不新建
UPDATE `sys_menu`
SET parent_id = IFNULL(@finance_dir_id, parent_id), menu_type = 'menu', icon = 'Tickets',
    path = '/finance/payable', component = 'finance/payable/index', permission = 'finance:payable:view',
    sort_order = 1, visible = '0', status = '0', remark = '往来流水、应付余额与账龄', deleted = 0, update_time = NOW()
WHERE `menu_code` = 'finance_payable';

UPDATE `sys_menu`
SET parent_id = IFNULL(@finance_dir_id, parent_id), menu_type = 'menu', icon = 'Wallet',
    path = '/finance/bill', component = 'finance/bill/index', permission = 'finance:bill:view',
    sort_order = 2, visible = '0', status = '0', remark = '发票登记与付款登记，审核后写往来台账', deleted = 0, update_time = NOW()
WHERE `menu_code` = 'finance_bill';

UPDATE `sys_menu`
SET parent_id = IFNULL(@finance_dir_id, parent_id), menu_type = 'menu', icon = 'Document',
    path = '/finance/statement', component = 'finance/statement/index', permission = 'finance:statement:view',
    sort_order = 3, visible = '0', status = '0', remark = '下单/收货/开票/付款四投影差额与导出', deleted = 0, update_time = NOW()
WHERE `menu_code` = 'finance_statement';

-- ------------------------------------------------------------
-- 4) 授权：超级管理员与采购运营（门店管理员与供应商本期不开放）
-- ------------------------------------------------------------
INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT r.id, m.id FROM `sys_role` r
JOIN `sys_menu` m ON m.deleted = 0
 AND m.`menu_code` IN ('finance', 'finance_payable', 'finance_bill', 'finance_statement',
                       'finance_bill_create', 'finance_bill_audit', 'finance_bill_cancel',
                       'finance_statement_export')
WHERE r.id IN (1, 2);

-- ------------------------------------------------------------
-- 5) 存量回填：把已有的三类单据投影成台账行
--    只跑一次的初始化对账，之后单据再变动由业务写入点负责；
--    已作废/已驳回/待审核的采购单整体不进（等价于正向行 + 反向行相抵）
-- ------------------------------------------------------------

-- 5.1 下单承诺（1）：按 purchase_order_item 行级；小计未填或为 0 时按数量 × 单价回算
INSERT IGNORE INTO `ledger_entry`
    (`party_type`, `party_id`, `party_name`, `entry_type`, `amount`, `biz_date`, `due_date`,
     `order_id`, `order_item_id`, `product_id`, `source_type`, `source_id`, `source_no`,
     `reverse_of`, `event_time`, `operator_id`, `operator_name`, `remark`, `idempotency_key`,
     `create_time`, `update_time`, `deleted`)
SELECT 'supplier', po.supplier_id, IFNULL(po.supplier_name, ''), '1',
       ROUND(IFNULL(NULLIF(i.subtotal, 0), i.quantity * IFNULL(i.unit_price, 0)), 2),
       COALESCE(DATE(po.audit_time), DATE(po.create_time), CURDATE()),
       NULL,
       po.id, i.id, i.product_id,
       'purchase_order_item', i.id, po.order_no,
       NULL, COALESCE(po.audit_time, po.create_time), po.operator_id, po.operator_name,
       '存量回填：采购单审核通过形成的下单承诺，无审核时间的旧单按录入日归期',
       CONCAT('1:purchase_order_item:', i.id),
       i.create_time, NOW(), 0
FROM `purchase_order_item` i
JOIN `purchase_order` po ON po.id = i.order_id
WHERE i.deleted = 0 AND po.deleted = 0
  AND IFNULL(po.status, '0') NOT IN ('9', '10', '11')
  AND IFNULL(i.quantity, 0) > 0
  -- 算出来是 0 的行不落库，与 LedgerSupport.record 跳过 0 金额的口径一致，否则流水列表里出现空行
  AND ROUND(IFNULL(NULLIF(i.subtotal, 0), i.quantity * IFNULL(i.unit_price, 0)), 2) <> 0
  AND po.supplier_id IS NOT NULL;

-- 5.2 收货应付（2）：Σ(实收 − 破损) × 采购单价，到期日按当时账期
--     状态含 3-异常：异常是处理中的标记，不等于这批货没收到，合格量照常入账；
--     因此第 6 节的重算必须与这里的过滤条件逐字一致，否则差额自检会报假差异
INSERT IGNORE INTO `ledger_entry`
    (`party_type`, `party_id`, `party_name`, `entry_type`, `amount`, `biz_date`, `due_date`,
     `order_id`, `order_item_id`, `product_id`, `source_type`, `source_id`, `source_no`,
     `reverse_of`, `event_time`, `operator_id`, `operator_name`, `remark`, `idempotency_key`,
     `create_time`, `update_time`, `deleted`)
SELECT 'supplier', po.supplier_id, IFNULL(po.supplier_name, ''), '2',
       ROUND((ri.actual_quantity - IFNULL(ri.damaged_quantity, 0)) * poi.unit_price, 2),
       COALESCE(DATE(rr.receiving_time), DATE(rr.create_time), CURDATE()),
       DATE_ADD(COALESCE(DATE(rr.receiving_time), DATE(rr.create_time), CURDATE()),
                INTERVAL IFNULL(s.payment_term_days, 30) DAY),
       po.id, ri.order_item_id, ri.product_id,
       'receiving_item', ri.id, po.order_no,
       NULL, COALESCE(rr.receiving_time, rr.create_time), rr.operator_id, rr.operator_name,
       '存量回填：门店收货确认形成的应付发生额，破损量已扣减',
       CONCAT('2:receiving_item:', ri.id),
       ri.create_time, NOW(), 0
FROM `receiving_item` ri
JOIN `receiving_record` rr ON rr.id = ri.receiving_id
JOIN `purchase_order_item` poi ON poi.id = ri.order_item_id
JOIN `purchase_order` po ON po.id = rr.order_id
LEFT JOIN `supplier` s ON s.id = po.supplier_id
WHERE ri.deleted = 0 AND rr.deleted = 0 AND poi.deleted = 0 AND po.deleted = 0
  AND rr.status IN ('1', '2', '3') AND rr.abnormal_placeholder = 0
  AND IFNULL(po.status, '0') NOT IN ('9', '10', '11')
  AND po.supplier_id IS NOT NULL
  AND poi.unit_price IS NOT NULL
  AND IFNULL(ri.actual_quantity, 0) - IFNULL(ri.damaged_quantity, 0) > 0;

-- 5.3 退供冲减（3）：已出库的采购退货出库单，按 wms_outbound_item 行级取负
--     操作人取审核人（没有审核人的旧单退回制单人）：退供是在审核放行那一刻改应付的，与 WmsOutboundSupport 传入的审核人同口径
INSERT IGNORE INTO `ledger_entry`
    (`party_type`, `party_id`, `party_name`, `entry_type`, `amount`, `biz_date`, `due_date`,
     `order_id`, `order_item_id`, `product_id`, `source_type`, `source_id`, `source_no`,
     `reverse_of`, `event_time`, `operator_id`, `operator_name`, `remark`, `idempotency_key`,
     `create_time`, `update_time`, `deleted`)
SELECT 'supplier', o.supplier_id, IFNULL(o.supplier_name, ''), '3',
       -ROUND(IFNULL(NULLIF(oi.amount, 0), oi.outbound_qty * IFNULL(oi.unit_price, 0)), 2),
       COALESCE(DATE(o.outbound_time), DATE(o.audit_time), DATE(o.create_time), CURDATE()),
       NULL, o.order_id, oi.order_item_id, oi.product_id,
       'wms_outbound_item', oi.id, o.outbound_no,
       NULL, COALESCE(o.outbound_time, o.audit_time, o.create_time),
       IFNULL(o.audit_id, o.operator_id), IFNULL(NULLIF(o.audit_name, ''), o.operator_name),
       '存量回填：采购退货出库冲减应付',
       CONCAT('3:wms_outbound_item:', oi.id),
       oi.create_time, NOW(), 0
FROM `wms_outbound_item` oi
JOIN `wms_outbound_order` o ON o.id = oi.outbound_id
WHERE oi.deleted = 0 AND o.deleted = 0
  AND o.outbound_type = '1' AND o.status = '1'
  AND o.supplier_id IS NOT NULL
  AND ROUND(IFNULL(NULLIF(oi.amount, 0), oi.outbound_qty * IFNULL(oi.unit_price, 0)), 2) <> 0;

-- 5.4 折让赔款（4）：已结案异常单的退款 + 赔偿，取负冲减应付
--     缺结案时间的行不回填（宁缺不造），第 6 节把数量报出来交人工补登
INSERT IGNORE INTO `ledger_entry`
    (`party_type`, `party_id`, `party_name`, `entry_type`, `amount`, `biz_date`, `due_date`,
     `order_id`, `order_item_id`, `product_id`, `source_type`, `source_id`, `source_no`,
     `reverse_of`, `event_time`, `operator_id`, `operator_name`, `remark`, `idempotency_key`,
     `create_time`, `update_time`, `deleted`)
SELECT 'supplier', po.supplier_id, IFNULL(po.supplier_name, ''), '4',
       -ROUND(IFNULL(a.refund_amount, 0) + IFNULL(a.compensation_amount, 0), 2),
       DATE(COALESCE(a.resolve_time, a.admin_handle_time)),
       NULL, a.order_id, NULL, NULL,
       'purchase_order_abnormal', a.id, po.order_no,
       NULL, COALESCE(a.resolve_time, a.admin_handle_time), a.operator_id, a.operator_name,
       '存量回填：履约异常结案的退款与赔偿，按冲减应付处理',
       CONCAT('4:purchase_order_abnormal:', a.id),
       a.create_time, NOW(), 0
FROM `purchase_order_abnormal` a
JOIN `purchase_order` po ON po.id = a.order_id
WHERE a.deleted = 0 AND po.deleted = 0
  AND a.abnormal_status = '2'
  AND IFNULL(po.status, '0') NOT IN ('9', '10', '11')
  AND po.supplier_id IS NOT NULL
  AND IFNULL(a.refund_amount, 0) + IFNULL(a.compensation_amount, 0) > 0
  AND COALESCE(a.resolve_time, a.admin_handle_time) IS NOT NULL;

-- ------------------------------------------------------------
-- 6) 落库结果自检
-- ------------------------------------------------------------
SELECT '往来台账流水表' AS item,
       IF(EXISTS(SELECT 1 FROM information_schema.TABLES
                  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ledger_entry'),
          'OK', 'MISSING：重跑第 1 节') AS status
UNION ALL
SELECT '结算单表 / 结算明细表',
       IF((SELECT COUNT(*) FROM information_schema.TABLES
            WHERE TABLE_SCHEMA = DATABASE()
              AND TABLE_NAME IN ('finance_bill', 'finance_bill_item')) = 2,
          'OK', 'MISSING：重跑第 1 节')
UNION ALL
SELECT 'ledger_entry 幂等键唯一索引（重跑回填依赖它）',
       IF(EXISTS(SELECT 1 FROM information_schema.STATISTICS
                  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ledger_entry'
                    AND INDEX_NAME = 'uk_ledger_idempotency' AND NON_UNIQUE = 0),
          'OK', 'MISSING：重跑第 1 节')
UNION ALL
SELECT 'period_key 生成列',
       IF(EXISTS(SELECT 1 FROM information_schema.COLUMNS
                  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ledger_entry'
                    AND COLUMN_NAME = 'period_key' AND GENERATION_EXPRESSION <> ''),
          'OK', 'MISSING：重跑第 1 节')
UNION ALL
SELECT '发票号唯一索引',
       IF(EXISTS(SELECT 1 FROM information_schema.STATISTICS
                  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'finance_bill'
                    AND INDEX_NAME = 'uk_invoice_no'),
          'OK', 'MISSING：表已存在时第 1 节不会补索引，需手工 ALTER 加 uk_invoice_no')
UNION ALL
SELECT 'supplier.payment_term_days',
       IF(EXISTS(SELECT 1 FROM information_schema.COLUMNS
                  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'supplier'
                    AND COLUMN_NAME = 'payment_term_days'),
          'OK', 'MISSING：重跑第 2 节')
UNION ALL
SELECT '财务一级目录（应为 1）',
       IF((SELECT COUNT(*) FROM `sys_menu` WHERE `menu_code` = 'finance' AND deleted = 0) = 1,
          'OK', '重跑第 3 节')
UNION ALL
SELECT '财务菜单（应为 3）',
       IF((SELECT COUNT(*) FROM `sys_menu`
            WHERE `menu_code` IN ('finance_payable', 'finance_bill', 'finance_statement')
              AND deleted = 0) = 3,
          'OK', '重跑第 3 节')
UNION ALL
SELECT '财务动作码（应为 4）',
       IF((SELECT COUNT(*) FROM `sys_menu`
            WHERE `menu_code` IN ('finance_bill_create', 'finance_bill_audit',
                                  'finance_bill_cancel', 'finance_statement_export')
              AND deleted = 0) = 4,
          'OK', '重跑第 3 节')
UNION ALL
SELECT '菜单 component 与 views 目录一致',
       IF((SELECT COUNT(*) FROM `sys_menu`
            WHERE `menu_code` IN ('finance_payable', 'finance_bill', 'finance_statement')
              AND deleted = 0
              AND `component` IN ('finance/payable/index', 'finance/bill/index',
                                  'finance/statement/index')) = 3,
          'OK', '重跑第 3 节')
UNION ALL
SELECT '授权角色（应为 2 个角色 × 8 个菜单 = 16 行）',
       IF((SELECT COUNT(*) FROM `sys_role_menu` rm
            JOIN `sys_menu` m ON m.id = rm.menu_id AND m.deleted = 0
           WHERE m.`menu_code` IN ('finance', 'finance_payable', 'finance_bill', 'finance_statement',
                                   'finance_bill_create', 'finance_bill_audit',
                                   'finance_bill_cancel', 'finance_statement_export')
             AND rm.role_id IN (1, 2)) = 16,
          'OK', '检查角色 1/2 与第 3 节菜单是否都存在')
UNION ALL
SELECT '回填分录分布（1/2/3/4 应分别约等于存量单据行数）',
       (SELECT GROUP_CONCAT(CONCAT(x.entry_type, '=', x.cnt) ORDER BY x.entry_type SEPARATOR ' / ')
          FROM (SELECT entry_type, COUNT(*) AS cnt FROM ledger_entry GROUP BY entry_type) x)
UNION ALL
SELECT '应付发生额（2+3+4 合计，含税）',
       (SELECT IFNULL(FORMAT(SUM(amount), 2), '0.00') FROM ledger_entry
         WHERE entry_type IN ('2', '3', '4'))
UNION ALL
SELECT '下单承诺额（1 合计）',
       (SELECT IFNULL(FORMAT(SUM(amount), 2), '0.00') FROM ledger_entry WHERE entry_type = '1')
UNION ALL
SELECT '收货行与重算差额（应为 0.00）',
       (SELECT IFNULL(FORMAT(
                 (SELECT SUM(amount) FROM ledger_entry WHERE entry_type = '2')
               - (SELECT SUM(ROUND((ri.actual_quantity - IFNULL(ri.damaged_quantity, 0)) * poi.unit_price, 2))
                    FROM receiving_item ri
                    JOIN receiving_record rr ON rr.id = ri.receiving_id AND rr.deleted = 0
                    JOIN purchase_order_item poi ON poi.id = ri.order_item_id AND poi.deleted = 0
                    JOIN purchase_order po ON po.id = rr.order_id AND po.deleted = 0
                   WHERE ri.deleted = 0 AND rr.status IN ('1', '2', '3') AND rr.abnormal_placeholder = 0
                     AND IFNULL(po.status, '0') NOT IN ('9', '10', '11')
                     AND po.supplier_id IS NOT NULL AND poi.unit_price IS NOT NULL
                     AND IFNULL(ri.actual_quantity, 0) - IFNULL(ri.damaged_quantity, 0) > 0), 2), '0.00'))
UNION ALL
SELECT '已收货但无收货台账行的收货明细（应为 0，非 0 多为缺单价）',
       (SELECT COUNT(*) FROM receiving_item ri
          JOIN receiving_record rr ON rr.id = ri.receiving_id AND rr.deleted = 0
          JOIN purchase_order_item poi ON poi.id = ri.order_item_id AND poi.deleted = 0
          JOIN purchase_order po ON po.id = rr.order_id AND po.deleted = 0
         WHERE ri.deleted = 0 AND rr.status IN ('1', '2', '3') AND rr.abnormal_placeholder = 0
           AND IFNULL(po.status, '0') NOT IN ('9', '10', '11')
           AND po.supplier_id IS NOT NULL
           AND IFNULL(ri.actual_quantity, 0) - IFNULL(ri.damaged_quantity, 0) > 0
           AND NOT EXISTS(SELECT 1 FROM ledger_entry le
                           WHERE le.idempotency_key = CONCAT('2:receiving_item:', ri.id)))
UNION ALL
SELECT '活跃采购单但无下单台账行（应为 0，非 0 多为明细数量为 0）',
       (SELECT COUNT(*) FROM purchase_order_item i
          JOIN purchase_order po ON po.id = i.order_id AND po.deleted = 0
         WHERE i.deleted = 0 AND IFNULL(po.status, '0') NOT IN ('9', '10', '11')
           AND IFNULL(i.quantity, 0) > 0 AND po.supplier_id IS NOT NULL
           AND NOT EXISTS(SELECT 1 FROM ledger_entry le
                           WHERE le.idempotency_key = CONCAT('1:purchase_order_item:', i.id)))
UNION ALL
SELECT '已结案赔款但缺结案时间未回填（需人工补登，非 0 不阻塞）',
       (SELECT COUNT(*) FROM purchase_order_abnormal a
          JOIN purchase_order po ON po.id = a.order_id AND po.deleted = 0
         WHERE a.deleted = 0 AND a.abnormal_status = '2'
           AND IFNULL(a.refund_amount, 0) + IFNULL(a.compensation_amount, 0) > 0
           AND COALESCE(a.resolve_time, a.admin_handle_time) IS NULL)
UNION ALL
SELECT '历史破损量折金额（本期只作提示，未生成折让行）',
       (SELECT IFNULL(FORMAT(SUM(IFNULL(ri.damaged_quantity, 0) * IFNULL(poi.unit_price, 0)), 2), '0.00')
          FROM receiving_item ri
          JOIN receiving_record rr ON rr.id = ri.receiving_id AND rr.deleted = 0
          JOIN purchase_order_item poi ON poi.id = ri.order_item_id AND poi.deleted = 0
         WHERE ri.deleted = 0 AND IFNULL(ri.damaged_quantity, 0) > 0)
UNION ALL
SELECT '反向行指不到被冲的原行（应为 0）',
       (SELECT COUNT(*) FROM ledger_entry le
          LEFT JOIN ledger_entry rt ON rt.id = le.reverse_of
         WHERE le.deleted = 0 AND le.reverse_of IS NOT NULL AND rt.id IS NULL);
