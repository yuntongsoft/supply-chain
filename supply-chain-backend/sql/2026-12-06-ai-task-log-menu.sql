-- ============================================================
-- AI 调用记录页（系统管理 → AI 调用记录）：只补菜单与授权，不动表结构
--   1) 菜单 system_ai_log 挂在系统管理目录下，排在 system_ai（AI 管理）之后
--   2) 页面组件 src/views/system/ai-logs.vue 与本脚本同批交付，单独跑菜单段会出现点开 404 的入口
--   3) 接口只有 GET /api/admin/ai/log/list 与 /api/admin/ai/log/status-count，都只读 ai_task_log，
--      因此复用列表权限 system:ai:view，不新增按钮动作码
--   4) 不建索引：这一页按 create_time 倒序翻页，量级是每次起草一行、保留期后物理删除，
--      现有 idx_pending(status, trigger_type, create_time) 已能支撑状态筛选；等真出现慢查询再加
-- 脚本幂等：菜单按 menu_code 定位，不写死 sys_menu 主键
-- ============================================================

-- 本机 mysql.exe 的会话字符集会协商成 gbk，中文种子不经这行会以 gbk 解释 UTF-8 字节而写坏
SET NAMES utf8mb4;

-- ------------------------------------------------------------
-- 0) 依赖自检：只报状态不中断，缺项时后面的菜单写入会落空
-- ------------------------------------------------------------
SELECT dependency, status FROM (
    SELECT 1 AS ord, 'sys_menu 与 sys_role_menu 表' AS dependency,
           IF((SELECT COUNT(*) FROM information_schema.TABLES
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME IN ('sys_menu', 'sys_role_menu')) = 2,
              'OK', 'MISSING：先执行 supply_chain.sql 基线') AS status
    UNION ALL
    SELECT 2, 'sys_menu 的 menu_code 唯一索引（幂等种子依赖它）',
           IF(EXISTS(SELECT 1 FROM information_schema.STATISTICS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_menu'
                  AND INDEX_NAME = 'uk_menu_code'),
              'OK', 'MISSING：先执行 2026-11-05-rbac-index-password.sql')
    UNION ALL
    SELECT 3, '系统管理目录（menu_code = system）',
           IF(EXISTS(SELECT 1 FROM sys_menu WHERE menu_code = 'system' AND deleted = 0),
              'OK', 'MISSING：父级取不到，本页不会注册路由')
    UNION ALL
    SELECT 4, 'AI 管理菜单（menu_code = system_ai）',
           IF(EXISTS(SELECT 1 FROM sys_menu WHERE menu_code = 'system_ai' AND deleted = 0),
              'OK', 'MISSING：先执行 2026-12-04-ai-foundation.sql，本页排在其后')
    UNION ALL
    SELECT 5, '角色 1 与 2（超级管理员 / 采购运营）',
           IF((SELECT COUNT(*) FROM sys_role WHERE id IN (1, 2) AND deleted = 0) = 2,
              'OK', 'MISSING：第 2 节的角色授权不会生效')
    UNION ALL
    SELECT 6, 'ai_task_log 表',
           IF(EXISTS(SELECT 1 FROM information_schema.TABLES
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ai_task_log'),
              'OK', 'MISSING：先执行 2026-12-04-ai-foundation.sql，页面会因缺表报 500')
    UNION ALL
    SELECT 7, '本页菜单是否被逻辑删除（menu_code = system_ai_log）',
           IF(EXISTS(SELECT 1 FROM sys_menu WHERE deleted = 1 AND menu_code = 'system_ai_log'),
              'EXISTS：uk_menu_code 会吞掉重建，第 1 节已就地复活', '无')
) d ORDER BY ord;

-- ------------------------------------------------------------
-- 1) 菜单：AI 调用记录
-- ------------------------------------------------------------
UPDATE `sys_menu` SET deleted = 0, status = '0', update_time = NOW()
WHERE `menu_code` = 'system_ai_log' AND deleted = 1;

SET @system_dir_id = (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'system' AND deleted = 0 LIMIT 1);
SELECT IF(@system_dir_id IS NULL,
          'SKIP：系统管理目录不存在，AI 调用记录菜单未写入',
          CONCAT('OK：系统管理目录 menu_id = ', @system_dir_id)) AS step_1_parent_check;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @system_dir_id, 'AI 调用记录', 'system_ai_log', 'menu', NULL, 'Tickets', '/system/ai-logs',
       'system/ai-logs', 'system:ai:view', 12, '0', '0', 'AI 调用审计的查询与筛选，只读', NOW(), NOW(), 0
FROM DUAL WHERE @system_dir_id IS NOT NULL;

UPDATE `sys_menu`
SET parent_id = IFNULL(@system_dir_id, parent_id), menu_name = 'AI 调用记录', menu_type = 'menu', icon = 'Tickets',
    path = '/system/ai-logs', component = 'system/ai-logs', permission = 'system:ai:view', sort_order = 12,
    visible = '0', status = '0', remark = 'AI 调用审计的查询与筛选，只读', deleted = 0, update_time = NOW()
WHERE `menu_code` = 'system_ai_log';

-- ------------------------------------------------------------
-- 2) 授权：只给超级管理员与采购运营，门店与供应商端没有这个入口
-- ------------------------------------------------------------
INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT r.id, m.id FROM `sys_role` r
JOIN `sys_menu` m ON m.deleted = 0 AND m.`menu_code` = 'system_ai_log'
WHERE r.id IN (1, 2);

-- ------------------------------------------------------------
-- 3) 落库结果自检
-- ------------------------------------------------------------
SELECT 'AI 调用记录菜单（应为 1）' AS item,
       (SELECT COUNT(*) FROM `sys_menu`
         WHERE `menu_code` = 'system_ai_log' AND deleted = 0) AS cnt,
       IF((SELECT COUNT(*) FROM `sys_menu`
             WHERE `menu_code` = 'system_ai_log' AND deleted = 0) = 1,
          'OK', '重跑第 1 节') AS status
UNION ALL
SELECT '菜单父级为系统管理',
       IFNULL((SELECT p.`menu_code` FROM `sys_menu` m
                JOIN `sys_menu` p ON p.id = m.parent_id AND p.deleted = 0
               WHERE m.`menu_code` = 'system_ai_log' AND m.deleted = 0 LIMIT 1), '缺失'),
       IF(IFNULL((SELECT p.`menu_code` FROM `sys_menu` m
                   JOIN `sys_menu` p ON p.id = m.parent_id AND p.deleted = 0
                  WHERE m.`menu_code` = 'system_ai_log' AND m.deleted = 0 LIMIT 1), '') = 'system',
          'OK', '检查系统管理目录是否存在')
UNION ALL
SELECT '菜单权限码（应为 system:ai:view）',
       IFNULL((SELECT `permission` FROM `sys_menu`
                WHERE `menu_code` = 'system_ai_log' AND deleted = 0 LIMIT 1), '缺失'),
       IF(IFNULL((SELECT `permission` FROM `sys_menu`
                   WHERE `menu_code` = 'system_ai_log' AND deleted = 0 LIMIT 1), '') = 'system:ai:view',
          'OK', '重跑第 1 节')
UNION ALL
SELECT '授权角色（应为 2 行）',
       (SELECT COUNT(*) FROM `sys_role_menu` rm
         JOIN `sys_menu` m ON m.id = rm.menu_id AND m.deleted = 0
        WHERE m.`menu_code` = 'system_ai_log' AND rm.role_id IN (1, 2)),
       IF((SELECT COUNT(*) FROM `sys_role_menu` rm
             JOIN `sys_menu` m ON m.id = rm.menu_id AND m.deleted = 0
            WHERE m.`menu_code` = 'system_ai_log' AND rm.role_id IN (1, 2)) = 2,
          'OK', '检查角色 1/2 是否存在');
