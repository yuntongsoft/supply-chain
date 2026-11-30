-- ============================================================
-- 菜单数据修复：仓储菜单编码错位 + 4 个系统管理按钮权限丢失
-- 日期：2026-11-20    分支：wms-dev
--
-- 现象（本地库 gitee_supply_chain 实测）：
--   1) sys_menu 里没有 menu_code = 'wms' / 'wms_inventory' / 'wms_inbound' /
--      'wms_inventory_log' 的行，但 id 7010-7013 四行的名称、路由、组件都是仓储页面；
--      这四行的 menu_code 分别是 system_role_delete、system_role_assign、
--      system_menu_add、system_menu_edit。
--   2) 因此 system:role:delete、system:role:assign、system:menu:add、system:menu:edit
--      四个按钮权限在全库不存在，角色管理里勾选不到「分配权限」等动作。
--   3) 二期出库单菜单段找不到父级目录，四条插入被 FROM DUAL 守卫跳过。
--
-- 成因：2026-11-05-rbac-index-password.sql 的按钮段不写死 ID，从 AUTO_INCREMENT = 7004 起自动编号，
--   占用了 7004-7036；2026-11-18-wms-inbound-inventory.sql 的 4) 段却把仓储菜单写死为 7010-7013，
--   INSERT ... ON DUPLICATE KEY UPDATE 命中主键后按更新列表覆盖了这四行，
--   而更新列表里没有 menu_code，于是旧行的编码留着、内容换成了仓储页面。
--   一期脚本的 4) 段已改为按 menu_code 幂等，本脚本只修数据。
--
-- 执行方式（可重复执行）：
--   mysql -uroot -p supply_chain < 2026-11-20-menu-repair.sql
--   执行完再跑一遍 2026-11-19-wms-outbound.sql，出库单菜单才会挂上目录。
-- ============================================================

-- ------------------------------------------------------------
-- 1) 修复前诊断：应列出 4 行编码错位的仓储菜单，missing_button 应列出 4 个按钮码
-- ------------------------------------------------------------
SELECT m.id AS menu_id, m.menu_code AS wrong_code, m.menu_name, m.menu_type, m.`path`
FROM `sys_menu` m
WHERE m.deleted = 0 AND m.`path` LIKE '/wms%' AND m.menu_code NOT LIKE 'wms%'
ORDER BY m.id;

SELECT x.menu_code AS missing_button
FROM (
    SELECT 'system_role_delete' AS menu_code
    UNION ALL SELECT 'system_role_assign'
    UNION ALL SELECT 'system_menu_add'
    UNION ALL SELECT 'system_menu_edit'
) x
LEFT JOIN `sys_menu` m ON m.menu_code = x.menu_code
WHERE m.id IS NULL;

-- ------------------------------------------------------------
-- 2) 把被覆盖的 4 行改回仓储菜单编码
--    目标编码已被占用时（说明仓储菜单本来就正常）用 LEFT JOIN 自表跳过，不会撞 uk_menu_code
-- ------------------------------------------------------------
UPDATE `sys_menu` m
LEFT JOIN `sys_menu` t ON t.`menu_code` = 'wms'
SET m.`menu_code` = 'wms', m.update_time = NOW()
WHERE m.`path` = '/wms' AND m.menu_type = 'directory' AND m.deleted = 0 AND t.id IS NULL;

UPDATE `sys_menu` m
LEFT JOIN `sys_menu` t ON t.`menu_code` = 'wms_inventory'
SET m.`menu_code` = 'wms_inventory', m.update_time = NOW()
WHERE m.`path` = '/wms/inventory' AND m.deleted = 0 AND t.id IS NULL;

UPDATE `sys_menu` m
LEFT JOIN `sys_menu` t ON t.`menu_code` = 'wms_inbound'
SET m.`menu_code` = 'wms_inbound', m.update_time = NOW()
WHERE m.`path` = '/wms/inbound' AND m.deleted = 0 AND t.id IS NULL;

UPDATE `sys_menu` m
LEFT JOIN `sys_menu` t ON t.`menu_code` = 'wms_inventory_log'
SET m.`menu_code` = 'wms_inventory_log', m.update_time = NOW()
WHERE m.`path` = '/wms/log' AND m.deleted = 0 AND t.id IS NULL;

-- 仓储目录的权限码留空（目录不参与接口鉴权），子菜单重新挂回目录
SET @wms_dir_id = (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'wms' AND `deleted` = 0 LIMIT 1);

UPDATE `sys_menu` SET permission = NULL, update_time = NOW()
WHERE `menu_code` = 'wms' AND permission IS NOT NULL;

UPDATE `sys_menu` SET parent_id = @wms_dir_id, update_time = NOW()
WHERE @wms_dir_id IS NOT NULL AND `menu_code` IN ('wms_inventory', 'wms_inbound', 'wms_inventory_log')
  AND `parent_id` <> @wms_dir_id;

-- ------------------------------------------------------------
-- 3) 重建被覆盖掉的 4 个系统管理按钮权限
--    父级按 menu_code 现取；排序沿用 2026-11-05-rbac-index-password.sql 7.2 的原始定义
-- ------------------------------------------------------------
SET @p_system_role := (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'system_role' AND `deleted` = 0 LIMIT 1);
SET @p_system_menu := (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'system_menu' AND `deleted` = 0 LIMIT 1);

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_system_role, '删除角色', 'system_role_delete', 'button', NULL, NULL, NULL, NULL, 'system:role:delete',
       3, '1', '0', '角色管理-删除角色', NOW(), NOW(), 0
FROM DUAL WHERE @p_system_role IS NOT NULL;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_system_role, '分配权限', 'system_role_assign', 'button', NULL, NULL, NULL, NULL, 'system:role:assign',
       4, '1', '0', '角色管理-分配菜单权限', NOW(), NOW(), 0
FROM DUAL WHERE @p_system_role IS NOT NULL;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_system_menu, '新增菜单', 'system_menu_add', 'button', NULL, NULL, NULL, NULL, 'system:menu:add',
       1, '1', '0', '菜单管理-新增菜单', NOW(), NOW(), 0
FROM DUAL WHERE @p_system_menu IS NOT NULL;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @p_system_menu, '编辑菜单', 'system_menu_edit', 'button', NULL, NULL, NULL, NULL, 'system:menu:edit',
       2, '1', '0', '菜单管理-编辑/启停用', NOW(), NOW(), 0
FROM DUAL WHERE @p_system_menu IS NOT NULL;

-- 被覆盖时这几行原有的角色授权跟着一起丢了，只补超级管理员；
-- 采购运营按 2026-11-05-rbac-index-password.sql 9.1 的口径不授予系统管理写权限
SET @role_super := (SELECT `id` FROM `sys_role` WHERE `role_code` = 'SUPER_ADMIN' AND `deleted` = 0 LIMIT 1);

INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT @role_super, m.`id` FROM `sys_menu` m
WHERE @role_super IS NOT NULL AND m.`deleted` = 0
  AND m.`menu_code` IN ('system_role_delete', 'system_role_assign', 'system_menu_add', 'system_menu_edit');

-- ------------------------------------------------------------
-- 4) 修复结果自检
--    期望：wms_dir_menu_code = wms；错位行数 = 0；四个按钮码齐了且已授权给角色 1；
--    出库单菜单行数为 0 是正常的，补跑 2026-11-19-wms-outbound.sql 第 3 节后应为 4
-- ------------------------------------------------------------
SELECT (SELECT menu_code FROM `sys_menu` WHERE `path` = '/wms' AND deleted = 0) AS wms_dir_menu_code,
       (SELECT COUNT(*) FROM `sys_menu` WHERE deleted = 0 AND `path` LIKE '/wms%'
          AND menu_code NOT LIKE 'wms%') AS wrong_code_rows,
       (SELECT COUNT(*) FROM `sys_menu` WHERE deleted = 0
          AND menu_code IN ('system_role_delete', 'system_role_assign', 'system_menu_add', 'system_menu_edit')) AS button_rows,
       (SELECT COUNT(*) FROM `sys_role_menu` rm
        JOIN `sys_menu` m ON m.id = rm.menu_id AND m.deleted = 0
        WHERE rm.role_id = 1 AND m.menu_code IN ('system_role_delete', 'system_role_assign',
                                                 'system_menu_add', 'system_menu_edit')) AS button_grants,
       (SELECT COUNT(*) FROM `sys_menu` WHERE deleted = 0 AND menu_code = 'wms_outbound') AS outbound_menu_rows;
