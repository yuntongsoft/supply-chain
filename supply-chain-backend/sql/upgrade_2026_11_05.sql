-- ============================================================
-- 2026-11-05 增量脚本（全量合并版）
-- 合并来源：upgrade_2026_11_05.sql、upgrade_2026_11_05_p0.sql、
--           upgrade_2026_11_05_p1.sql、upgrade_2026_11_05_p2.sql、
--           upgrade_2026_11_05_p3.sql
-- 执行顺序：
--   1) 前置检查：唯一索引重复数据（应全部返回 0 行）
--   2) 收货记录异常叠加列
--   3) 唯一索引：兼容逻辑删除 + 防重复建单
--   4) 操作日志内容字段扩容：sys_log.operation_content -> text
--   5) 采购单明细索引与履约状态列注释
--   6) 种子账号密码：无盐 MD5 -> BCrypt
--   7) 管理端接口级权限（RBAC）补齐：按钮权限菜单 + 角色授权
--   8) 消息权限码整理
--   9) 角色菜单数据清理
--  10) 查询索引补齐
-- 说明：
--   - 全部幂等，可重复执行；需要 MySQL 8.0.13+（函数索引）。
--   - 第 1 部分只做检查、不改数据；若返回结果，需先人工确认保留哪条，
--     否则第 3 部分建索引会因 ERROR 1062 失败。
--   - 第 7 部分依赖 sys_role/sys_menu 基础数据；第 8、9 部分需在第 7 部分之后。
-- ============================================================


-- ============================================================
-- 1) 前置检查：以下查询应全部返回 0 行
--    存在重复数据时，唯一索引无法创建，需先人工合并或逻辑删除多余记录。
-- ============================================================

SELECT `product_code`, COUNT(*) AS `duplicate_count`, GROUP_CONCAT(`id` ORDER BY `id`) AS `ids`
FROM `product` WHERE `deleted` = 0 GROUP BY `product_code` HAVING COUNT(*) > 1;

SELECT `store_code`, COUNT(*) AS `duplicate_count`, GROUP_CONCAT(`id` ORDER BY `id`) AS `ids`
FROM `store` WHERE `deleted` = 0 GROUP BY `store_code` HAVING COUNT(*) > 1;

SELECT `account`, COUNT(*) AS `duplicate_count`, GROUP_CONCAT(`id` ORDER BY `id`) AS `ids`
FROM `store_account` WHERE `deleted` = 0 GROUP BY `account` HAVING COUNT(*) > 1;

SELECT `account`, COUNT(*) AS `duplicate_count`, GROUP_CONCAT(`id` ORDER BY `id`) AS `ids`
FROM `supplier_account` WHERE `deleted` = 0 GROUP BY `account` HAVING COUNT(*) > 1;

SELECT `username`, COUNT(*) AS `duplicate_count`, GROUP_CONCAT(`id` ORDER BY `id`) AS `ids`
FROM `sys_user` WHERE `deleted` = 0 GROUP BY `username` HAVING COUNT(*) > 1;

SELECT `product_id`, `supplier_id`, COUNT(*) AS `duplicate_count`, GROUP_CONCAT(`id` ORDER BY `id`) AS `ids`
FROM `product_supplier_binding` WHERE `deleted` = 0 GROUP BY `product_id`, `supplier_id` HAVING COUNT(*) > 1;

SELECT `inquiry_id`, `supplier_id`, COUNT(*) AS `duplicate_count`, GROUP_CONCAT(`id` ORDER BY `id`) AS `ids`
FROM `quote` WHERE `deleted` = 0 GROUP BY `inquiry_id`, `supplier_id` HAVING COUNT(*) > 1;

SELECT `quote_id`, `inquiry_item_id`, COUNT(*) AS `duplicate_count`, GROUP_CONCAT(`id` ORDER BY `id`) AS `item_ids`
FROM `quote_item` WHERE `deleted` = 0 AND `inquiry_item_id` IS NOT NULL
GROUP BY `quote_id`, `inquiry_item_id` HAVING COUNT(*) > 1;

SELECT `inquiry_id`, `supplier_id`, COUNT(*) AS `duplicate_count`, GROUP_CONCAT(`id` ORDER BY `id`) AS `order_ids`
FROM `purchase_order` WHERE `deleted` = 0 AND `inquiry_id` IS NOT NULL
GROUP BY `inquiry_id`, `supplier_id` HAVING COUNT(*) > 1;

SELECT `order_id`, `store_id`, COUNT(*) AS `duplicate_count`, GROUP_CONCAT(`id` ORDER BY `id`) AS `record_ids`
FROM `receiving_record` WHERE `deleted` = 0
GROUP BY `order_id`, `store_id` HAVING COUNT(*) > 1;


-- ============================================================
-- 2) 收货记录异常叠加列
-- 内容：
--   pre_abnormal_status  记录被异常覆盖前的收货状态，异常解除后据此还原
--   abnormal_placeholder 标记该记录是为异常临时创建的空记录，异常解除后直接删除
-- 背景：
--   异常流程原先会无条件把收货记录改为「异常」并在解除时物理删除，
--   导致门店已收货的状态、时间、备注、操作人被异常流程冲掉。
--   现在异常只叠加标记，解除时按这两列还原或清理。
-- 说明：幂等，可重复执行。
-- ============================================================

SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `receiving_record` ADD COLUMN `pre_abnormal_status` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT ''异常前收货状态'' AFTER `status`',
    'SELECT 1')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'receiving_record'
    AND COLUMN_NAME = 'pre_abnormal_status'
);
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `receiving_record` ADD COLUMN `abnormal_placeholder` tinyint NOT NULL DEFAULT 0 COMMENT ''异常临时占位记录'' AFTER `pre_abnormal_status`',
    'SELECT 1')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'receiving_record'
    AND COLUMN_NAME = 'abnormal_placeholder'
);
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;


-- ============================================================
-- 3) 唯一索引
-- 3.1 兼容逻辑删除：把 deleted 普通列改为函数列 IF(deleted=0, 0, NULL)。
--     逻辑删除后重建同编码数据时，旧索引（含 deleted 列）会误报唯一冲突，
--     且同一组合只能存在一条已删除历史。
--     做法：旧索引存在且不含函数列时先删除，再按函数索引重建。
-- 3.2 新增防重复建单索引：应用层已有校验，双击/超时重试/多实例仍可能重复写入。
-- 说明：幂等，可重复执行。
-- ============================================================

-- ---------- 3.1.1 product.uk_product_code ----------
SET @ddl = (
  SELECT IF(
    (SELECT COUNT(*) FROM information_schema.STATISTICS
      WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'product'
        AND INDEX_NAME = 'uk_product_code') > 0
    AND (SELECT COUNT(*) FROM information_schema.STATISTICS
      WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'product'
        AND INDEX_NAME = 'uk_product_code' AND EXPRESSION IS NOT NULL) = 0,
    'ALTER TABLE `product` DROP INDEX `uk_product_code`', 'SELECT 1'));
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `product` ADD UNIQUE INDEX `uk_product_code` (`product_code`, (IF(`deleted` = 0, 0, NULL)))',
    'SELECT 1')
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'product' AND INDEX_NAME = 'uk_product_code');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ---------- 3.1.2 store.uk_store_code ----------
SET @ddl = (
  SELECT IF(
    (SELECT COUNT(*) FROM information_schema.STATISTICS
      WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'store'
        AND INDEX_NAME = 'uk_store_code') > 0
    AND (SELECT COUNT(*) FROM information_schema.STATISTICS
      WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'store'
        AND INDEX_NAME = 'uk_store_code' AND EXPRESSION IS NOT NULL) = 0,
    'ALTER TABLE `store` DROP INDEX `uk_store_code`', 'SELECT 1'));
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `store` ADD UNIQUE INDEX `uk_store_code` (`store_code`, (IF(`deleted` = 0, 0, NULL)))',
    'SELECT 1')
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'store' AND INDEX_NAME = 'uk_store_code');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ---------- 3.1.3 store_account.uk_account ----------
SET @ddl = (
  SELECT IF(
    (SELECT COUNT(*) FROM information_schema.STATISTICS
      WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'store_account'
        AND INDEX_NAME = 'uk_account') > 0
    AND (SELECT COUNT(*) FROM information_schema.STATISTICS
      WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'store_account'
        AND INDEX_NAME = 'uk_account' AND EXPRESSION IS NOT NULL) = 0,
    'ALTER TABLE `store_account` DROP INDEX `uk_account`', 'SELECT 1'));
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `store_account` ADD UNIQUE INDEX `uk_account` (`account`, (IF(`deleted` = 0, 0, NULL)))',
    'SELECT 1')
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'store_account' AND INDEX_NAME = 'uk_account');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ---------- 3.1.4 supplier_account.uk_account ----------
SET @ddl = (
  SELECT IF(
    (SELECT COUNT(*) FROM information_schema.STATISTICS
      WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'supplier_account'
        AND INDEX_NAME = 'uk_account') > 0
    AND (SELECT COUNT(*) FROM information_schema.STATISTICS
      WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'supplier_account'
        AND INDEX_NAME = 'uk_account' AND EXPRESSION IS NOT NULL) = 0,
    'ALTER TABLE `supplier_account` DROP INDEX `uk_account`', 'SELECT 1'));
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `supplier_account` ADD UNIQUE INDEX `uk_account` (`account`, (IF(`deleted` = 0, 0, NULL)))',
    'SELECT 1')
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'supplier_account' AND INDEX_NAME = 'uk_account');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ---------- 3.1.5 sys_user.uk_username ----------
SET @ddl = (
  SELECT IF(
    (SELECT COUNT(*) FROM information_schema.STATISTICS
      WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_user'
        AND INDEX_NAME = 'uk_username') > 0
    AND (SELECT COUNT(*) FROM information_schema.STATISTICS
      WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_user'
        AND INDEX_NAME = 'uk_username' AND EXPRESSION IS NOT NULL) = 0,
    'ALTER TABLE `sys_user` DROP INDEX `uk_username`', 'SELECT 1'));
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `sys_user` ADD UNIQUE INDEX `uk_username` (`username`, (IF(`deleted` = 0, 0, NULL)))',
    'SELECT 1')
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_user' AND INDEX_NAME = 'uk_username');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ---------- 3.1.6 product_supplier_binding.uk_product_supplier ----------
SET @ddl = (
  SELECT IF(
    (SELECT COUNT(*) FROM information_schema.STATISTICS
      WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'product_supplier_binding'
        AND INDEX_NAME = 'uk_product_supplier') > 0
    AND (SELECT COUNT(*) FROM information_schema.STATISTICS
      WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'product_supplier_binding'
        AND INDEX_NAME = 'uk_product_supplier' AND EXPRESSION IS NOT NULL) = 0,
    'ALTER TABLE `product_supplier_binding` DROP INDEX `uk_product_supplier`', 'SELECT 1'));
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `product_supplier_binding` ADD UNIQUE INDEX `uk_product_supplier` (`product_id`, `supplier_id`, (IF(`deleted` = 0, 0, NULL)))',
    'SELECT 1')
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'product_supplier_binding'
    AND INDEX_NAME = 'uk_product_supplier');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ---------- 3.1.7 receiving_record.uk_order_store ----------
-- 原索引把 deleted 作为普通索引列，逻辑删除后 deleted=1，
-- 同一订单+门店第二次「异常解决」时会再次写入 deleted=1，
-- 与已删除历史行冲突（ERROR 1062），导致整个异常处理事务回滚。
-- 新索引对已删除行使用 NULL 表达式，NULL 不参与唯一性判定。
SET @ddl = (
  SELECT IF(
    (SELECT COUNT(*) FROM information_schema.STATISTICS
      WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'receiving_record'
        AND INDEX_NAME = 'uk_order_store') > 0
    AND (SELECT COUNT(*) FROM information_schema.STATISTICS
      WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'receiving_record'
        AND INDEX_NAME = 'uk_order_store' AND EXPRESSION IS NOT NULL) = 0,
    'ALTER TABLE `receiving_record` DROP INDEX `uk_order_store`', 'SELECT 1'));
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `receiving_record` ADD UNIQUE INDEX `uk_order_store` (`order_id`, `store_id`, (IF(`deleted` = 0, 0, NULL)))',
    'SELECT 1')
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'receiving_record'
    AND INDEX_NAME = 'uk_order_store');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ---------- 3.2.1 quote.uk_quote_inquiry_supplier ----------
-- 防止同一询价单重复生成供应商报价单
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `quote` ADD UNIQUE INDEX `uk_quote_inquiry_supplier` (`inquiry_id`, `supplier_id`, (IF(`deleted` = 0, 0, NULL)))',
    'SELECT 1')
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'quote' AND INDEX_NAME = 'uk_quote_inquiry_supplier');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ---------- 3.2.2 quote_item.uk_quote_inquiry_item ----------
-- 供应商提交报价会先逻辑删除旧明细再重建，应用层同时校验每条询价明细只出现一次；
-- 历史数据或异常重试仍可能在同一报价单下产生重复明细，导致比价、采购数量重复累加。
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `quote_item` ADD UNIQUE INDEX `uk_quote_inquiry_item` (`quote_id`, `inquiry_item_id`, (IF(`deleted` = 0, 0, NULL)))',
    'SELECT 1')
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'quote_item' AND INDEX_NAME = 'uk_quote_inquiry_item');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ---------- 3.2.3 purchase_order.uk_inquiry_supplier ----------
-- 自动择优下单与直接询价下单都要求一张询价单对一个供应商只建一张采购单，
-- 此前只有应用层校验，双击/超时重试/多实例仍可能重复建单。
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `purchase_order` ADD UNIQUE INDEX `uk_inquiry_supplier` (`inquiry_id`, `supplier_id`, (IF(`deleted` = 0, 0, NULL)))',
    'SELECT 1')
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_order' AND INDEX_NAME = 'uk_inquiry_supplier');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;


-- ============================================================
-- 4) 操作日志内容字段扩容
-- 作用：sys_log.operation_content 由 varchar(500) 改为 text。
-- 背景：切面会把注解描述与请求参数拼成一段内容，其中参数已截到 500 字符，
--       再拼接「描述 | 参数: 」后整体超过 500，插入会因超长失败；
--       saveAsync 吞掉异常后表现为操作日志静默丢失。
--       日志内容属自由文本，改用 text 避免后续再次扩列。
-- 说明：幂等，可重复执行。
-- ============================================================

SET @ddl = (
  SELECT IF(DATA_TYPE <> 'text',
    'ALTER TABLE `sys_log` MODIFY COLUMN `operation_content` text CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL COMMENT ''操作内容''',
    'SELECT 1')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'sys_log'
    AND COLUMN_NAME = 'operation_content'
);
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;


-- ============================================================
-- 5) 采购单明细索引与履约状态列注释
-- 5.1 增加 (order_id, store_id) 复合索引：
--     收货、配货、发货与异常处理大量按「采购单 + 门店」查询明细。
-- 5.2 修正 picking_status 列注释：
--     该列在发货后被写入收货状态，原注释「0-未配货，1-已配货」与代码实际取值不符。
-- 说明：幂等，可重复执行。
-- ============================================================

SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `purchase_order_item` ADD INDEX `idx_order_store` (`order_id`, `store_id`)',
    'SELECT 1')
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'purchase_order_item'
    AND INDEX_NAME = 'idx_order_store');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

ALTER TABLE `purchase_order_item`
  MODIFY COLUMN `picking_status` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL
    COMMENT '明细履约状态（0-未配货/待收货，1-已收货，2-部分收货，3-异常）';


-- ============================================================
-- 6) 种子账号密码升级为 BCrypt
-- 仅替换仍为初始 MD5 的账号，已改过密码的账号不受影响；明文不变，仍为 123456。
-- 说明：幂等，可重复执行。
-- ============================================================

UPDATE `store_account`
SET `password` = '$2a$10$Bp1L2.m8qSsnmIywb5jDZuaQPJDHX.sKZg6IpN84dzRtktVOsc5Zi'
WHERE `password` = '0192023a7bbd73250516f069df18b500';

UPDATE `supplier_account`
SET `password` = '$2a$10$Bp1L2.m8qSsnmIywb5jDZuaQPJDHX.sKZg6IpN84dzRtktVOsc5Zi'
WHERE `password` = '0192023a7bbd73250516f069df18b500';

UPDATE `sys_user`
SET `password` = '$2a$10$Bp1L2.m8qSsnmIywb5jDZuaQPJDHX.sKZg6IpN84dzRtktVOsc5Zi'
WHERE `password` IN ('0192023a7bbd73250516f069df18b500', 'e10adc3949ba59abbe56e057f20f883e');


-- ============================================================
-- 7) 管理端接口级权限（RBAC）补齐
-- 背景：后端已为 /api/admin/** 写接口加 @SaCheckPermission，权限标识统一从
--       sys_user -> sys_role -> sys_role_menu -> sys_menu.permission 解析。
-- 本部分只做两件事：
--   1) 为每个动作权限新增一条 button 类型菜单（按钮只承载权限标识，不在侧栏渲染）；
--   2) 给 SUPER_ADMIN 补齐全部菜单，给 PURCHASE_OP 补齐业务动作权限。
-- 说明：
--   - 可重复执行（menu_code 唯一 + INSERT IGNORE），不删除任何历史数据。
--   - 父级菜单或 role_code 取不到时按钮段会整段跳过，只报 Affected rows: 0，
--     判断依据见 7.8 自检。
--   - 页面级 view 权限已存在于对应菜单行，无需新增。
--   - 自定义角色需在「角色管理」中手动勾选按钮授权。
-- ============================================================

-- 7.1) 解析各页面菜单ID（按唯一 menu_code 查询，避免硬编码 ID 与现场数据冲突）
SET @p_system_user := (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'system_user' AND `deleted` = 0 LIMIT 1);
SET @p_system_role := (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'system_role' AND `deleted` = 0 LIMIT 1);
SET @p_system_menu := (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'system_menu' AND `deleted` = 0 LIMIT 1);
SET @p_system_dict := (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'system_dictionary' AND `deleted` = 0 LIMIT 1);
SET @p_system_config := (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'system_config' AND `deleted` = 0 LIMIT 1);
SET @p_system_message := (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'system_message' AND `deleted` = 0 LIMIT 1);
SET @p_file_config := (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'file-config' AND `deleted` = 0 LIMIT 1);
SET @p_file_manage := (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'file-manage' AND `deleted` = 0 LIMIT 1);
SET @p_purchase_request := (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'purchase_request' AND `deleted` = 0 LIMIT 1);
SET @p_inquiry := (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'inquiry' AND `deleted` = 0 LIMIT 1);
SET @p_purchase_order := (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'purchase_order' AND `deleted` = 0 LIMIT 1);
SET @p_purchase_order_abnormal := (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'purchase_order_abnormal' AND `deleted` = 0 LIMIT 1);
SET @p_product_list := (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'product_list' AND `deleted` = 0 LIMIT 1);
SET @p_product_category := (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'product_category' AND `deleted` = 0 LIMIT 1);
SET @p_product_binding := (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'product_binding' AND `deleted` = 0 LIMIT 1);
SET @p_store := (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'store' AND `deleted` = 0 LIMIT 1);
SET @p_supplier := (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'supplier' AND `deleted` = 0 LIMIT 1);
SET @p_report := (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'report_overview' AND `deleted` = 0 LIMIT 1);

-- 7.2) 系统管理动作按钮
INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_system_user, '新增用户', 'system_user_add', 'button', NULL, NULL, NULL, NULL, 'system:user:add', 1, '1', '0', '用户管理-新增用户', NOW(), NOW(), 0 FROM DUAL WHERE @p_system_user IS NOT NULL;
INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_system_user, '编辑用户', 'system_user_edit', 'button', NULL, NULL, NULL, NULL, 'system:user:edit', 2, '1', '0', '用户管理-编辑/启停用', NOW(), NOW(), 0 FROM DUAL WHERE @p_system_user IS NOT NULL;
INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_system_user, '删除用户', 'system_user_delete', 'button', NULL, NULL, NULL, NULL, 'system:user:delete', 3, '1', '0', '用户管理-删除用户', NOW(), NOW(), 0 FROM DUAL WHERE @p_system_user IS NOT NULL;
INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_system_user, '重置密码', 'system_user_reset_password', 'button', NULL, NULL, NULL, NULL, 'system:user:reset-password', 4, '1', '0', '用户管理-重置密码', NOW(), NOW(), 0 FROM DUAL WHERE @p_system_user IS NOT NULL;

INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_system_role, '新增角色', 'system_role_add', 'button', NULL, NULL, NULL, NULL, 'system:role:add', 1, '1', '0', '角色管理-新增角色', NOW(), NOW(), 0 FROM DUAL WHERE @p_system_role IS NOT NULL;
INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_system_role, '编辑角色', 'system_role_edit', 'button', NULL, NULL, NULL, NULL, 'system:role:edit', 2, '1', '0', '角色管理-编辑/启停用', NOW(), NOW(), 0 FROM DUAL WHERE @p_system_role IS NOT NULL;
INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_system_role, '删除角色', 'system_role_delete', 'button', NULL, NULL, NULL, NULL, 'system:role:delete', 3, '1', '0', '角色管理-删除角色', NOW(), NOW(), 0 FROM DUAL WHERE @p_system_role IS NOT NULL;
INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_system_role, '分配权限', 'system_role_assign', 'button', NULL, NULL, NULL, NULL, 'system:role:assign', 4, '1', '0', '角色管理-分配菜单权限', NOW(), NOW(), 0 FROM DUAL WHERE @p_system_role IS NOT NULL;

INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_system_menu, '新增菜单', 'system_menu_add', 'button', NULL, NULL, NULL, NULL, 'system:menu:add', 1, '1', '0', '菜单管理-新增菜单', NOW(), NOW(), 0 FROM DUAL WHERE @p_system_menu IS NOT NULL;
INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_system_menu, '编辑菜单', 'system_menu_edit', 'button', NULL, NULL, NULL, NULL, 'system:menu:edit', 2, '1', '0', '菜单管理-编辑/启停用', NOW(), NOW(), 0 FROM DUAL WHERE @p_system_menu IS NOT NULL;
INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_system_menu, '删除菜单', 'system_menu_delete', 'button', NULL, NULL, NULL, NULL, 'system:menu:delete', 3, '1', '0', '菜单管理-删除菜单', NOW(), NOW(), 0 FROM DUAL WHERE @p_system_menu IS NOT NULL;

INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_system_dict, '维护字典', 'system_dictionary_edit', 'button', NULL, NULL, NULL, NULL, 'system:dictionary:edit', 1, '1', '0', '数据字典-新增/编辑/删除', NOW(), NOW(), 0 FROM DUAL WHERE @p_system_dict IS NOT NULL;
INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_system_config, '维护参数', 'system_config_edit', 'button', NULL, NULL, NULL, NULL, 'system:config:edit', 1, '1', '0', '系统参数-新增/编辑/删除', NOW(), NOW(), 0 FROM DUAL WHERE @p_system_config IS NOT NULL;
INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_system_message, '维护消息配置', 'system_message_edit', 'button', NULL, NULL, NULL, NULL, 'system:message:edit', 1, '1', '0', '消息配置-新增/编辑/启停用', NOW(), NOW(), 0 FROM DUAL WHERE @p_system_message IS NOT NULL;
INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_system_message, '发送通知', 'system_message_send', 'button', NULL, NULL, NULL, NULL, 'system:message:send', 2, '1', '0', '消息管理-发送通知', NOW(), NOW(), 0 FROM DUAL WHERE @p_system_message IS NOT NULL;

-- 7.3) 文件管理动作按钮
INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_file_config, '维护文件配置', 'file_config_edit', 'button', NULL, NULL, NULL, NULL, 'file:config:edit', 1, '1', '0', '文件配置-新增/编辑/删除', NOW(), NOW(), 0 FROM DUAL WHERE @p_file_config IS NOT NULL;
INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_file_manage, '删除文件', 'file_delete', 'button', NULL, NULL, NULL, NULL, 'file:delete', 1, '1', '0', '文件列表-删除文件', NOW(), NOW(), 0 FROM DUAL WHERE @p_file_manage IS NOT NULL;

-- 7.4) 采购业务动作按钮
INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_purchase_request, '要货审核', 'purchase_request_audit', 'button', NULL, NULL, NULL, NULL, 'purchaseRequest:audit', 1, '1', '0', '要货审核-审核/批量审核', NOW(), NOW(), 0 FROM DUAL WHERE @p_purchase_request IS NOT NULL;
INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_purchase_request, '导入汇总', 'purchase_request_import', 'button', NULL, NULL, NULL, NULL, 'purchaseRequest:import', 2, '1', '0', '要货审核-导入汇总', NOW(), NOW(), 0 FROM DUAL WHERE @p_purchase_request IS NOT NULL;

INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_inquiry, '创建询价', 'inquiry_create', 'button', NULL, NULL, NULL, NULL, 'inquiry:create', 1, '1', '0', '询价管理-自动/手动/直接询价', NOW(), NOW(), 0 FROM DUAL WHERE @p_inquiry IS NOT NULL;
INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_inquiry, '定标与报价操作', 'inquiry_award', 'button', NULL, NULL, NULL, NULL, 'inquiry:award', 2, '1', '0', '询价管理-选中/取消/调价/分配/关闭', NOW(), NOW(), 0 FROM DUAL WHERE @p_inquiry IS NOT NULL;

INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_purchase_order, '生成采购单', 'purchase_order_create', 'button', NULL, NULL, NULL, NULL, 'purchaseOrder:create', 1, '1', '0', '采购履约-生成采购单', NOW(), NOW(), 0 FROM DUAL WHERE @p_purchase_order IS NOT NULL;
INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_purchase_order, '编辑采购单', 'purchase_order_edit', 'button', NULL, NULL, NULL, NULL, 'purchaseOrder:edit', 2, '1', '0', '采购履约-编辑采购单', NOW(), NOW(), 0 FROM DUAL WHERE @p_purchase_order IS NOT NULL;

INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_purchase_order_abnormal, '处理异常', 'purchase_order_abnormal_handle', 'button', NULL, NULL, NULL, NULL, 'purchaseOrder:abnormal:handle', 1, '1', '0', '履约异常-标记/处理/关闭', NOW(), NOW(), 0 FROM DUAL WHERE @p_purchase_order_abnormal IS NOT NULL;

-- 7.5) 基础档案动作按钮
INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_product_list, '维护商品', 'product_edit', 'button', NULL, NULL, NULL, NULL, 'product:edit', 1, '1', '0', '商品列表-新增/编辑/上下架/删除', NOW(), NOW(), 0 FROM DUAL WHERE @p_product_list IS NOT NULL;
INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_product_category, '维护分类', 'product_category_edit', 'button', NULL, NULL, NULL, NULL, 'product:category:edit', 1, '1', '0', '商品分类-新增/编辑/删除', NOW(), NOW(), 0 FROM DUAL WHERE @p_product_category IS NOT NULL;
INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_product_binding, '维护供应商绑定', 'product_binding_edit', 'button', NULL, NULL, NULL, NULL, 'product:binding:edit', 1, '1', '0', '供应商绑定-绑定/解绑', NOW(), NOW(), 0 FROM DUAL WHERE @p_product_binding IS NOT NULL;

INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_store, '维护门店', 'store_edit', 'button', NULL, NULL, NULL, NULL, 'store:edit', 1, '1', '0', '门店管理-新增/编辑/启停用/删除', NOW(), NOW(), 0 FROM DUAL WHERE @p_store IS NOT NULL;
INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_store, '维护门店账号', 'store_account_edit', 'button', NULL, NULL, NULL, NULL, 'store:account:edit', 2, '1', '0', '门店账号-新增/编辑/启停用/重置密码', NOW(), NOW(), 0 FROM DUAL WHERE @p_store IS NOT NULL;

INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_supplier, '维护供应商', 'supplier_edit', 'button', NULL, NULL, NULL, NULL, 'supplier:edit', 1, '1', '0', '供应商管理-新增/编辑/启停用/删除', NOW(), NOW(), 0 FROM DUAL WHERE @p_supplier IS NOT NULL;
INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_supplier, '供应商审核', 'supplier_audit', 'button', NULL, NULL, NULL, NULL, 'supplier:audit', 2, '1', '0', '供应商管理-准入审核', NOW(), NOW(), 0 FROM DUAL WHERE @p_supplier IS NOT NULL;
INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_supplier, '维护供应商账号', 'supplier_account_edit', 'button', NULL, NULL, NULL, NULL, 'supplier:account:edit', 3, '1', '0', '供应商账号-新增/编辑/启停用/重置密码', NOW(), NOW(), 0 FROM DUAL WHERE @p_supplier IS NOT NULL;

-- 7.6) 报表导出按钮
INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_report, '导出报表', 'report_export', 'button', NULL, NULL, NULL, NULL, 'report:export', 1, '1', '0', '报表中心-导出', NOW(), NOW(), 0 FROM DUAL WHERE @p_report IS NOT NULL;

-- 7.7) 角色授权
-- 7.7.1 超级管理员：授予全部菜单（含本次新增按钮），避免新增功能后无权限可用
SET @role_super := (SELECT `id` FROM `sys_role` WHERE `role_code` = 'SUPER_ADMIN' AND `deleted` = 0 LIMIT 1);
INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT @role_super, m.`id` FROM `sys_menu` m
WHERE @role_super IS NOT NULL AND m.`deleted` = 0;

-- 7.7.2 采购运营：只补业务动作权限，不授予系统管理、文件配置等后台写权限
SET @role_purchase := (SELECT `id` FROM `sys_role` WHERE `role_code` = 'PURCHASE_OP' AND `deleted` = 0 LIMIT 1);
INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT @role_purchase, m.`id` FROM `sys_menu` m
WHERE @role_purchase IS NOT NULL AND m.`deleted` = 0
  AND m.`permission` IN (
    'purchaseRequest:audit', 'purchaseRequest:import',
    'inquiry:create', 'inquiry:award',
    'purchaseOrder:create', 'purchaseOrder:edit',
    'purchaseOrder:abnormal:handle',
    'product:edit', 'product:category:edit', 'product:binding:edit',
    'store:edit', 'store:account:edit',
    'supplier:edit', 'supplier:audit', 'supplier:account:edit',
    'report:export'
  );

-- 7.8) 落库结果自检
-- 7.2~7.6 的 33 个按钮全部由 7.1 的父级 ID 驱动，父级页面菜单在库里取不到时
-- （被逻辑删除、或 menu_code 与现场不一致）FROM DUAL 守卫会整段跳过，客户端只显示
-- Affected rows: 0；7.7 的角色授权同理靠 role_code 取 ID。这里把取不到的项列出来，
-- 前两条查询返回空集、第三条 actual 等于 expected，就说明本节全部落库。
SELECT v.menu_code AS missing_parent, IF(v.parent_id IS NULL, '未解析到菜单ID，其下按钮未写入', 'OK') AS status
FROM (
    SELECT 'system_user' AS menu_code, @p_system_user AS parent_id
    UNION ALL SELECT 'system_role', @p_system_role
    UNION ALL SELECT 'system_menu', @p_system_menu
    UNION ALL SELECT 'system_dictionary', @p_system_dict
    UNION ALL SELECT 'system_config', @p_system_config
    UNION ALL SELECT 'system_message', @p_system_message
    UNION ALL SELECT 'file-config', @p_file_config
    UNION ALL SELECT 'file-manage', @p_file_manage
    UNION ALL SELECT 'purchase_request', @p_purchase_request
    UNION ALL SELECT 'inquiry', @p_inquiry
    UNION ALL SELECT 'purchase_order', @p_purchase_order
    UNION ALL SELECT 'purchase_order_abnormal', @p_purchase_order_abnormal
    UNION ALL SELECT 'product_list', @p_product_list
    UNION ALL SELECT 'product_category', @p_product_category
    UNION ALL SELECT 'product_binding', @p_product_binding
    UNION ALL SELECT 'store', @p_store
    UNION ALL SELECT 'supplier', @p_supplier
    UNION ALL SELECT 'report_overview', @p_report
) v WHERE v.parent_id IS NULL;

SELECT 'SUPER_ADMIN' AS missing_role, '未解析到角色ID，7.7.1 全量授权未生效' AS status
FROM DUAL WHERE @role_super IS NULL
UNION ALL
SELECT 'PURCHASE_OP', '未解析到角色ID，7.7.2 业务动作授权未生效'
FROM DUAL WHERE @role_purchase IS NULL;

SELECT 33 AS expected,
       (SELECT COUNT(*) FROM `sys_menu` WHERE deleted = 0 AND menu_type = 'button'
          AND FIND_IN_SET(menu_code, 'system_user_add,system_user_edit,system_user_delete,system_user_reset_password,system_role_add,system_role_edit,system_role_delete,system_role_assign,system_menu_add,system_menu_edit,system_menu_delete,system_dictionary_edit,system_config_edit,system_message_edit,system_message_send,file_config_edit,file_delete,purchase_request_audit,purchase_request_import,inquiry_create,inquiry_award,purchase_order_create,purchase_order_edit,purchase_order_abnormal_handle,product_edit,product_category_edit,product_binding_edit,store_edit,store_account_edit,supplier_edit,supplier_audit,supplier_account_edit,report_export')) AS actual,
       (SELECT COUNT(*) FROM `sys_menu` WHERE deleted = 1 AND menu_type = 'button'
          AND FIND_IN_SET(menu_code, 'system_user_add,system_user_edit,system_user_delete,system_user_reset_password,system_role_add,system_role_edit,system_role_delete,system_role_assign,system_menu_add,system_menu_edit,system_menu_delete,system_dictionary_edit,system_config_edit,system_message_edit,system_message_send,file_config_edit,file_delete,purchase_request_audit,purchase_request_import,inquiry_create,inquiry_award,purchase_order_create,purchase_order_edit,purchase_order_abnormal_handle,product_edit,product_category_edit,product_binding_edit,store_edit,store_account_edit,supplier_edit,supplier_audit,supplier_account_edit,report_export')) AS soft_deleted;


-- ============================================================
-- 8) 消息权限码整理
-- 背景：
--   菜单 23「消息管理」原权限码为 message:view，命名与系统管理其他页面不一致；
--   菜单 22「消息配置」与菜单 23 之前共用 system:message:view，导致两个页面无法分别授权。
-- 处理：
--   8.1 消息管理页统一为 system:message:view；
--   8.2 消息配置页拆分为 system:message:config:view（对应后端 SysNoticeConfigController 读接口）；
--   8.3 发送通知按钮挂到实际使用它的消息管理页下，权限树位置与页面一致。
-- 角色授权按 menu_id 关联，本部分只改菜单自身属性，无需调整 sys_role_menu。
-- ============================================================

UPDATE `sys_menu`
SET `permission` = 'system:message:view',
    `update_time` = NOW()
WHERE `menu_code` = 'message'
  AND `deleted` = 0
  AND `permission` = 'message:view';

UPDATE `sys_menu`
SET `permission` = 'system:message:config:view',
    `update_time` = NOW()
WHERE `menu_code` = 'system_message'
  AND `deleted` = 0
  AND `permission` = 'system:message:view';

SET @p_message_page := (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'message' AND `deleted` = 0 LIMIT 1);
UPDATE `sys_menu`
SET `parent_id` = @p_message_page,
    `update_time` = NOW()
WHERE `menu_code` = 'system_message_send'
  AND `deleted` = 0
  AND @p_message_page IS NOT NULL
  AND `parent_id` <> @p_message_page;


-- ============================================================
-- 9) 角色菜单数据清理
-- 9.1 收回采购运营对用户管理/角色管理的授权
-- 背景：
--   种子数据给 PURCHASE_OP 关联了 system_user/system_role 两个子菜单，但没有上级目录。
--   菜单树补齐上级后，这两个页面会连同「系统管理」目录一起出现在采购运营侧栏，
--   与「采购运营不授予系统管理」的角色定位不符。
-- 处理：
--   只删除内置采购运营角色与这两个页面菜单的关联，不影响其他角色与按钮授权。
-- 9.2 清理指向已不存在菜单的孤儿关联（历史上的 7002/7003 未随菜单重建一并删除）
-- ============================================================

DELETE rm FROM `sys_role_menu` rm
JOIN `sys_role` r ON r.`id` = rm.`role_id`
JOIN `sys_menu` m ON m.`id` = rm.`menu_id`
WHERE r.`role_code` = 'PURCHASE_OP'
  AND r.`deleted` = 0
  AND m.`menu_code` IN ('system_user', 'system_role');

DELETE rm FROM `sys_role_menu` rm
LEFT JOIN `sys_menu` m ON m.`id` = rm.`menu_id`
WHERE m.`id` IS NULL;


-- ============================================================
-- 10) 查询索引补齐
-- 背景：以下查询在实际使用中为高频路径，缺少对应索引会随数据量线性变慢：
--   - file_upload_info 按 对象类型/对象ID/状态 过滤并按 create_time 倒序，原表只有主键索引；
--   - purchase_order 管理端列表固定 deleted = 0 并按创建时间倒序；
--   - purchase_order_abnormal 门店端列表按 store_id + deleted 过滤；
--   - purchase_order_item 报表按 product_id 聚合。
-- 说明：幂等，可重复执行；不加唯一约束，不影响现有数据。
-- ============================================================

SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `file_upload_info` ADD INDEX `idx_object_type_time` (`object_type`, `status`, `create_time`)',
    'SELECT 1')
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'file_upload_info'
    AND INDEX_NAME = 'idx_object_type_time');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `file_upload_info` ADD INDEX `idx_object_id_time` (`object_id`, `status`, `create_time`)',
    'SELECT 1')
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'file_upload_info'
    AND INDEX_NAME = 'idx_object_id_time');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `file_upload_info` ADD INDEX `idx_status_time` (`status`, `create_time`)',
    'SELECT 1')
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'file_upload_info'
    AND INDEX_NAME = 'idx_status_time');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `file_upload_info` ADD INDEX `idx_filename` (`filename`)',
    'SELECT 1')
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'file_upload_info'
    AND INDEX_NAME = 'idx_filename');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `purchase_order` ADD INDEX `idx_deleted_create_time` (`deleted`, `create_time`)',
    'SELECT 1')
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_order'
    AND INDEX_NAME = 'idx_deleted_create_time');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `purchase_order_abnormal` ADD INDEX `idx_store_time` (`store_id`, `deleted`, `create_time`)',
    'SELECT 1')
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_order_abnormal'
    AND INDEX_NAME = 'idx_store_time');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `purchase_order_item` ADD INDEX `idx_product` (`product_id`)',
    'SELECT 1')
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_order_item'
    AND INDEX_NAME = 'idx_product');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;


-- ============================================================
-- 执行后自检（取消注释后执行）
-- ============================================================
-- 1) 收货记录异常叠加列应均存在
-- SELECT COLUMN_NAME, COLUMN_TYPE, COLUMN_DEFAULT FROM information_schema.COLUMNS
-- WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'receiving_record'
--   AND COLUMN_NAME IN ('pre_abnormal_status', 'abnormal_placeholder');

-- 2) 每个唯一索引应各有 1 个函数列（EXPRESSION 非空）
-- SELECT TABLE_NAME, INDEX_NAME, COLUMN_NAME, EXPRESSION FROM information_schema.STATISTICS
-- WHERE TABLE_SCHEMA = DATABASE()
--   AND INDEX_NAME IN ('uk_product_code', 'uk_store_code', 'uk_account', 'uk_username',
--                      'uk_product_supplier', 'uk_order_store', 'uk_quote_inquiry_supplier',
--                      'uk_quote_inquiry_item', 'uk_inquiry_supplier')
-- ORDER BY TABLE_NAME, INDEX_NAME, SEQ_IN_INDEX;

-- 3) 操作日志内容列应为 text
-- SELECT DATA_TYPE FROM information_schema.COLUMNS
-- WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_log' AND COLUMN_NAME = 'operation_content';

-- 4) 采购明细索引应返回两列
-- SELECT COLUMN_NAME, SEQ_IN_INDEX FROM information_schema.STATISTICS
-- WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_order_item'
--   AND INDEX_NAME = 'idx_order_store' ORDER BY SEQ_IN_INDEX;

-- 5) 按钮权限应返回 33 条
-- SELECT COUNT(*) AS button_count FROM `sys_menu` WHERE `menu_type` = 'button' AND `deleted` = 0;

-- 6) 消息权限码：消息管理 system:message:view，消息配置 system:message:config:view
-- SELECT `menu_code`, `permission`, `parent_id` FROM `sys_menu`
-- WHERE `menu_code` IN ('message', 'system_message', 'system_message_send') AND `deleted` = 0;

-- 7) 采购运营不应再有系统管理页面关联，以下应返回 0 行
-- SELECT rm.* FROM `sys_role_menu` rm
-- JOIN `sys_role` r ON r.`id` = rm.`role_id`
-- JOIN `sys_menu` m ON m.`id` = rm.`menu_id`
-- WHERE r.`role_code` = 'PURCHASE_OP' AND m.`menu_code` IN ('system_user', 'system_role');
