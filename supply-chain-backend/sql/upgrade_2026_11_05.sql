-- ============================================================
-- 2026-11-05 增量脚本（合并版）
-- 内容与执行顺序：
--   1) 管理端接口级权限（RBAC）补齐：按钮权限菜单 + 角色授权
--   2) 消息权限码整理：消息管理统一为 system:message:view，消息配置拆为 system:message:config:view
--   3) 收货记录唯一索引修复：部分唯一索引，允许多条已删除历史
--   4) 操作日志内容字段扩容：sys_log.operation_content -> text
--   5) 角色菜单数据清理：收回采购运营的系统管理页面、清理孤儿关联
-- 说明：
--   - 全部幂等，可重复执行。
--   - 第 1 部分依赖 sys_role/sys_menu 基础数据；第 2、5 部分需在第 1 部分之后。
-- ============================================================


-- ============================================================
-- 1) 管理端接口级权限（RBAC）补齐
-- 背景：后端已为 /api/admin/** 写接口加 @SaCheckPermission，权限标识统一从
--       sys_user -> sys_role -> sys_role_menu -> sys_menu.permission 解析。
-- 本部分只做两件事：
--   1) 为每个动作权限新增一条 button 类型菜单（按钮只承载权限标识，不在侧栏渲染）；
--   2) 给 SUPER_ADMIN 补齐全部菜单，给 PURCHASE_OP 补齐业务动作权限。
-- 说明：
--   - 可重复执行（menu_code 唯一 + INSERT IGNORE），不删除任何历史数据。
--   - 页面级 view 权限已存在于对应菜单行，无需新增。
--   - 自定义角色需在「角色管理」中手动勾选按钮授权。
-- ============================================================

-- 1.1) 解析各页面菜单ID（按唯一 menu_code 查询，避免硬编码 ID 与现场数据冲突）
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

-- 1.2) 系统管理动作按钮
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

-- 1.3) 文件管理动作按钮
INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_file_config, '维护文件配置', 'file_config_edit', 'button', NULL, NULL, NULL, NULL, 'file:config:edit', 1, '1', '0', '文件配置-新增/编辑/删除', NOW(), NOW(), 0 FROM DUAL WHERE @p_file_config IS NOT NULL;
INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_file_manage, '删除文件', 'file_delete', 'button', NULL, NULL, NULL, NULL, 'file:delete', 1, '1', '0', '文件列表-删除文件', NOW(), NOW(), 0 FROM DUAL WHERE @p_file_manage IS NOT NULL;

-- 1.4) 采购业务动作按钮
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

-- 1.5) 基础档案动作按钮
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

-- 1.6) 报表导出按钮
INSERT IGNORE INTO `sys_menu` (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`, `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_report, '导出报表', 'report_export', 'button', NULL, NULL, NULL, NULL, 'report:export', 1, '1', '0', '报表中心-导出', NOW(), NOW(), 0 FROM DUAL WHERE @p_report IS NOT NULL;

-- 1.7) 角色授权
-- 1.7.1 超级管理员：授予全部菜单（含本次新增按钮），避免新增功能后无权限可用
SET @role_super := (SELECT `id` FROM `sys_role` WHERE `role_code` = 'SUPER_ADMIN' AND `deleted` = 0 LIMIT 1);
INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT @role_super, m.`id` FROM `sys_menu` m
WHERE @role_super IS NOT NULL AND m.`deleted` = 0;

-- 1.7.2 采购运营：只补业务动作权限，不授予系统管理、文件配置等后台写权限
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

-- 1.8) 自检：应返回 33 条按钮权限
-- SELECT COUNT(*) AS button_count FROM `sys_menu` WHERE `menu_type` = 'button' AND `deleted` = 0;


-- ============================================================
-- 2) 消息权限码整理
-- 背景：
--   菜单 23「消息管理」原权限码为 message:view，命名与系统管理其他页面不一致；
--   菜单 22「消息配置」与菜单 23 之前共用 system:message:view，导致两个页面无法分别授权。
-- 处理：
--   2.1 消息管理页统一为 system:message:view；
--   2.2 消息配置页拆分为 system:message:config:view（对应后端 SysNoticeConfigController 读接口）；
--   2.3 发送通知按钮挂到实际使用它的消息管理页下，权限树位置与页面一致。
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

-- 自检：消息管理应为 system:message:view，消息配置应为 system:message:config:view
-- SELECT `menu_code`, `permission`, `parent_id` FROM `sys_menu`
-- WHERE `menu_code` IN ('message', 'system_message', 'system_message_send') AND `deleted` = 0;


-- ============================================================
-- 3) 收货记录唯一索引修复
-- 作用：
--   将 uk_order_store(order_id, store_id, deleted) 改为仅约束未删除记录的部分唯一索引。
-- 背景：
--   原索引把 deleted 作为普通索引列，逻辑删除后 deleted=1，
--   同一订单+门店第二次“异常解决”时会再次写入 deleted=1，
--   与已删除历史行冲突（ERROR 1062），导致整个异常处理事务回滚。
--   新索引对已删除行使用 NULL 表达式，NULL 不参与唯一性判定，
--   因此仍保证“同一订单+门店只有一条有效收货记录”，同时允许多条已删除历史记录。
-- 说明：幂等，可重复执行；需要 MySQL 8.0.13+（函数索引）
-- ============================================================

SET @ddl = (
  SELECT IF(COUNT(*) > 0,
    'ALTER TABLE `receiving_record` DROP INDEX `uk_order_store`, ADD UNIQUE INDEX `uk_order_store` (`order_id`, `store_id`, (IF(`deleted` = 0, 0, NULL)))',
    'SELECT 1')
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'receiving_record'
    AND INDEX_NAME = 'uk_order_store'
    AND COLUMN_NAME = 'deleted'
);
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;


-- ============================================================
-- 4) 操作日志内容字段扩容
-- 作用：
--   sys_log.operation_content 由 varchar(500) 改为 text。
-- 背景：
--   切面会把注解描述与请求参数拼成一段内容，其中参数已截到 500 字符，
--   再拼接“描述 | 参数: ”后整体超过 500，插入会因超长失败；
--   saveAsync 吞掉异常后表现为操作日志静默丢失。
--   日志内容属自由文本，改用 text 避免后续再次扩列。
-- 说明：幂等，可重复执行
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
-- 5) 角色菜单数据清理
-- 5.1 收回采购运营对用户管理/角色管理的授权
-- 背景：
--   种子数据给 PURCHASE_OP 关联了 system_user/system_role 两个子菜单，但没有上级目录。
--   菜单树补齐上级后，这两个页面会连同「系统管理」目录一起出现在采购运营侧栏，
--   与「采购运营不授予系统管理」的角色定位不符。
-- 处理：
--   只删除内置采购运营角色与这两个页面菜单的关联，不影响其他角色与按钮授权。
-- ============================================================

DELETE rm FROM `sys_role_menu` rm
JOIN `sys_role` r ON r.`id` = rm.`role_id`
JOIN `sys_menu` m ON m.`id` = rm.`menu_id`
WHERE r.`role_code` = 'PURCHASE_OP'
  AND r.`deleted` = 0
  AND m.`menu_code` IN ('system_user', 'system_role');

-- 5.2 清理指向已不存在菜单的孤儿关联（历史上的 7002/7003 未随菜单重建一并删除）
DELETE rm FROM `sys_role_menu` rm
LEFT JOIN `sys_menu` m ON m.`id` = rm.`menu_id`
WHERE m.`id` IS NULL;

-- 自检：以下查询应返回 0 行
-- SELECT rm.* FROM `sys_role_menu` rm
-- JOIN `sys_role` r ON r.`id` = rm.`role_id`
-- JOIN `sys_menu` m ON m.`id` = rm.`menu_id`
-- WHERE r.`role_code` = 'PURCHASE_OP' AND m.`menu_code` IN ('system_user', 'system_role');
