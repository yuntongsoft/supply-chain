-- ============================================================
-- 六期：单据作废冲销
--   1) 入库单作废按「入库作废回滚」（类型 13）反向冲销，需要 wmsInbound:cancel 动作码
--   2) 出库单作废扩展到已出库，按「出库作废回滚」（类型 14）反向冲回，复用已有 wmsOutbound:cancel
--   3) 刷新 wms_inventory_log.change_type 列注释，去掉类型 14 的“预留”字样
-- 脚本幂等：菜单按 menu_code 定位，重复执行只刷新字段与授权
-- ============================================================

-- ------------------------------------------------------------
-- 0) 依赖自检：仓储目录与入库单菜单必须已由一期脚本写入
-- ------------------------------------------------------------
SET @wms_dir_id = (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'wms' AND `deleted` = 0 LIMIT 1);
SET @wms_inbound_id = (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'wms_inbound' AND `deleted` = 0 LIMIT 1);

SELECT IF(@wms_dir_id IS NULL,
          'SKIP：缺少 deleted=0 的仓储目录，请先执行 2026-11-18-wms-inbound-inventory.sql',
          CONCAT('OK：仓储目录 menu_id = ', @wms_dir_id)) AS step_0_wms_dir_check;
SELECT IF(@wms_inbound_id IS NULL,
          'SKIP：缺少入库单菜单，请先执行 2026-11-18-wms-inbound-inventory.sql',
          CONCAT('OK：入库单 menu_id = ', @wms_inbound_id)) AS step_0_inbound_check;

-- ------------------------------------------------------------
-- 1) 入库单作废动作码
--    uk_menu_code 会挡住逻辑删除后的重建，先把 deleted 置回再插
-- ------------------------------------------------------------
UPDATE `sys_menu` SET deleted = 0, status = '0', update_time = NOW()
WHERE `menu_code` = 'wms_inbound_cancel' AND deleted = 1;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @wms_inbound_id, '作废入库单', 'wms_inbound_cancel', 'button', NULL, NULL, NULL, NULL, 'wmsInbound:cancel',
       1, '1', '0', '入库单-作废已入库单据并按合格数反向冲销', NOW(), NOW(), 0
FROM DUAL WHERE @wms_inbound_id IS NOT NULL;

-- 已存在时刷新到与前端一致，并重新挂回入库单菜单
UPDATE `sys_menu`
SET parent_id = IFNULL(@wms_inbound_id, parent_id), menu_name = '作废入库单', menu_type = 'button',
    permission = 'wmsInbound:cancel', visible = '1', status = '0',
    remark = '入库单-作废已入库单据并按合格数反向冲销', deleted = 0, update_time = NOW()
WHERE `menu_code` = 'wms_inbound_cancel' AND @wms_inbound_id IS NOT NULL;

-- 出库单作废的说明同步为覆盖已出库单据，权限码不变
UPDATE `sys_menu`
SET remark = '出库单-作废待审核或已出库单据（已出库反向冲回）', update_time = NOW()
WHERE `menu_code` = 'wms_outbound_cancel' AND deleted = 0;

-- ------------------------------------------------------------
-- 2) 授权：超级管理员与采购运营，附带仓储目录与入库单菜单
-- ------------------------------------------------------------
INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT r.id, m.id FROM `sys_role` r
JOIN `sys_menu` m ON m.deleted = 0
    AND m.`menu_code` IN ('wms', 'wms_inbound', 'wms_inbound_cancel')
WHERE r.id IN (1, 2);

-- ------------------------------------------------------------
-- 3) 流水变动类型注释：类型 14 已实际写入
--    列不存在时（未执行一期脚本）跳过，避免整段脚本中断
-- ------------------------------------------------------------
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
            'SELECT ''SKIP：缺少 wms_inventory_log.change_type，请先执行 2026-11-18-wms-inbound-inventory.sql'' AS step_3_comment',
            CONCAT('ALTER TABLE `wms_inventory_log` MODIFY COLUMN `change_type` varchar(32) ',
                   'CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL DEFAULT '''' ',
                   'COMMENT ''变动类型: 1-采购入库 2-期初入库 3-盘盈入库 4-调拨入库 5-其他入库 6-退货入库 ',
                   '7-报损出库 8-盘亏出库 9-调拨出库 10-退供出库 11-领用出库 12-其他出库 13-入库作废回滚 14-出库作废回滚'''))
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'wms_inventory_log'
    AND COLUMN_NAME = 'change_type');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ------------------------------------------------------------
-- 4) 落库结果自检：应看到 仓储目录 / 入库单 / 作废入库单 / 作废出库单 四行
-- ------------------------------------------------------------
SELECT m.menu_code, m.id AS menu_id, m.parent_id, m.menu_type, m.permission,
       (SELECT GROUP_CONCAT(r.id ORDER BY r.id) FROM `sys_role_menu` rm
         JOIN `sys_role` r ON r.id = rm.role_id WHERE rm.menu_id = m.id) AS granted_roles
FROM `sys_menu` m
WHERE m.deleted = 0
  AND m.menu_code IN ('wms', 'wms_inbound', 'wms_inbound_cancel', 'wms_outbound_cancel')
ORDER BY m.menu_type DESC, m.sort_order;

SELECT '入库单作废按钮' AS item,
       (SELECT COUNT(*) FROM `sys_menu`
        WHERE deleted = 0 AND menu_code = 'wms_inbound_cancel' AND permission = 'wmsInbound:cancel') AS cnt,
       IF((SELECT COUNT(*) FROM `sys_menu`
           WHERE deleted = 0 AND menu_code = 'wms_inbound_cancel' AND permission = 'wmsInbound:cancel') = 1,
          'OK', '重跑第 1 节') AS status;
