-- ============================================================
-- 菜单结构调整（2026-11-01）
-- 目标：把原先平铺的菜单重组为两级结构，配合左侧「图标导航栏 + 二级面板」布局
--   采购管理：要货审核 / 询价管理 / 采购履约 / 履约异常
--   基础档案：商品管理（商品列表、分类、供应商绑定）/ 门店管理 / 供应商管理
--   数据看板：运营看板
--   数据报表：报表中心
--   系统管理：用户、角色、菜单、字典、参数、日志、消息配置、消息管理、文件管理
-- 本脚本可重复执行（幂等），仅新增/更新菜单，不删除任何历史菜单。
-- ============================================================

-- 1) 新增一级目录与运营看板、报表中心菜单
INSERT INTO `sys_menu` VALUES (7000, 0, '采购管理', 'purchase', 'directory', NULL, 'ShoppingCart', '/purchase', '', 'purchase:view', 1, '0', '0', '采购管理（要货/询价/采购/异常）', NOW(), NOW(), 0)
ON DUPLICATE KEY UPDATE parent_id = VALUES(parent_id), menu_name = VALUES(menu_name), menu_type = VALUES(menu_type), icon = VALUES(icon), path = VALUES(path), component = VALUES(component), permission = VALUES(permission), sort_order = VALUES(sort_order), visible = VALUES(visible), status = VALUES(status), remark = VALUES(remark), deleted = 0;

INSERT INTO `sys_menu` VALUES (7001, 0, '基础档案', 'basic', 'directory', NULL, 'Files', '/basic', '', 'basic:view', 2, '0', '0', '基础档案（商品/门店/供应商）', NOW(), NOW(), 0)
ON DUPLICATE KEY UPDATE parent_id = VALUES(parent_id), menu_name = VALUES(menu_name), menu_type = VALUES(menu_type), icon = VALUES(icon), path = VALUES(path), component = VALUES(component), permission = VALUES(permission), sort_order = VALUES(sort_order), visible = VALUES(visible), status = VALUES(status), remark = VALUES(remark), deleted = 0;

INSERT INTO `sys_menu` VALUES (7002, 0, '数据看板', 'dashboard', 'directory', NULL, 'DataAnalysis', '/dashboard', '', NULL, 0, '0', '0', '数据看板', NOW(), NOW(), 0)
ON DUPLICATE KEY UPDATE parent_id = VALUES(parent_id), menu_name = VALUES(menu_name), menu_type = VALUES(menu_type), icon = VALUES(icon), path = VALUES(path), component = VALUES(component), permission = VALUES(permission), sort_order = VALUES(sort_order), visible = VALUES(visible), status = VALUES(status), remark = VALUES(remark), deleted = 0;

INSERT INTO `sys_menu` VALUES (7003, 7002, '运营看板', 'dashboard_overview', 'menu', NULL, 'DataAnalysis', '/dashboard', 'dashboard/index', NULL, 1, '0', '0', '运营看板', NOW(), NOW(), 0)
ON DUPLICATE KEY UPDATE parent_id = VALUES(parent_id), menu_name = VALUES(menu_name), menu_type = VALUES(menu_type), icon = VALUES(icon), path = VALUES(path), component = VALUES(component), permission = VALUES(permission), sort_order = VALUES(sort_order), visible = VALUES(visible), status = VALUES(status), remark = VALUES(remark), deleted = 0;

INSERT INTO `sys_menu` VALUES (1000, 10, '报表中心', 'report_overview', 'menu', NULL, 'DataLine', '/report', 'report/index', 'report:view', 1, '0', '0', '数据报表首页', NOW(), NOW(), 0)
ON DUPLICATE KEY UPDATE parent_id = VALUES(parent_id), menu_name = VALUES(menu_name), menu_type = VALUES(menu_type), icon = VALUES(icon), path = VALUES(path), component = VALUES(component), permission = VALUES(permission), sort_order = VALUES(sort_order), visible = VALUES(visible), status = VALUES(status), remark = VALUES(remark), deleted = 0;

-- 2) 调整既有菜单的父级与排序
-- 采购管理
UPDATE `sys_menu` SET parent_id = 7000, sort_order = 1 WHERE id = 1;   -- 要货审核
UPDATE `sys_menu` SET parent_id = 7000, sort_order = 2 WHERE id = 2;   -- 询价管理
UPDATE `sys_menu` SET parent_id = 7000, sort_order = 3 WHERE id = 3;   -- 采购履约
UPDATE `sys_menu` SET parent_id = 7000, sort_order = 4, menu_name = '履约异常' WHERE id = 24; -- 履约异常

-- 基础档案
UPDATE `sys_menu` SET parent_id = 7001, sort_order = 1 WHERE id = 4;   -- 商品管理（目录）
UPDATE `sys_menu` SET parent_id = 7001, sort_order = 2 WHERE id = 6;   -- 门店管理
UPDATE `sys_menu` SET parent_id = 7001, sort_order = 3 WHERE id = 8;   -- 供应商管理

-- 数据报表：由叶子菜单改为目录，实际页面挂到报表中心（1000）
UPDATE `sys_menu` SET parent_id = 0, menu_type = 'directory', component = '', sort_order = 3 WHERE id = 10;

-- 系统管理：把消息管理、文件管理收进系统管理下
UPDATE `sys_menu` SET parent_id = 0, sort_order = 4 WHERE id = 11;
UPDATE `sys_menu` SET parent_id = 11, sort_order = 9 WHERE id = 23;    -- 消息管理
UPDATE `sys_menu` SET parent_id = 11, sort_order = 10 WHERE id = 176;  -- 文件管理（目录）

-- 详情页保持隐藏，挂在根节点，不参与侧栏渲染
UPDATE `sys_menu` SET parent_id = 0, sort_order = 999, visible = '1' WHERE id = 7;  -- 门店详情
UPDATE `sys_menu` SET parent_id = 0, sort_order = 999, visible = '1' WHERE id = 9;  -- 供应商档案

-- 3) 为新父级补授权（只补超级管理员与采购运营，不影响门店/供应商角色）
INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`) SELECT r.id, 7000 FROM `sys_role` r WHERE r.id IN (1, 2);
INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`) SELECT r.id, 7001 FROM `sys_role` r WHERE r.id IN (1, 2);
INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`) SELECT r.id, 7002 FROM `sys_role` r WHERE r.id IN (1, 2);
INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`) SELECT r.id, 7003 FROM `sys_role` r WHERE r.id IN (1, 2);
INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`) SELECT r.id, 1000 FROM `sys_role` r WHERE r.id IN (1, 2);

-- 4) 让自增主键跳过自定义大 ID
ALTER TABLE `sys_menu` AUTO_INCREMENT = 7004;

-- 5) 只保留本仓库已实现页面的菜单入口，其余隐藏（visible = '1'），
--    避免侧栏出现点开即 404 的入口（历史 WMS/销售/运输/财务/商城/餐饮/报表子页等）。
--    保留：采购管理、基础档案、数据看板、数据报表、系统管理 及其详情页。
UPDATE `sys_menu` SET visible = '1'
WHERE id NOT IN (
    -- 一级目录与看板
    7000, 7001, 7002, 7003, 10, 11,
    -- 采购管理
    1, 2, 3, 24,
    -- 基础档案
    4, 6, 8, 12, 13, 14,
    -- 数据报表
    1000,
    -- 系统管理
    15, 16, 18, 19, 20, 21, 22, 23, 176, 177, 178,
    -- 隐藏详情页（保持隐藏）
    7, 9
);
