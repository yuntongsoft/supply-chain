-- ============================================================
-- AI-2 补货建议：策略表、建议表、管理端菜单与动作码
--   1) replenishment_policy 只存计算参数，不存业务单据
--   2) replenishment_suggestion 是建议状态的唯一载体：status 0数据不足/1待处理/2已采纳/3已忽略；
--      采纳后由门店建要货单回写 request_id，撤回与驳回再退回 1，不设「已失效」状态值
--   3) 不设 replenishment:adopt：采纳动作在门店端建要货单接口，管理端没有对应写接口
--   4) ai_task_id 指向本批建议共用的 ai_task_log 行，采纳回写按业务行里落库的 id 反查
--   5) 唯一键只保证同一天同店同品一行，跨日期的重复提示靠 ignored_until 冷却判断
-- 脚本幂等：建表 IF NOT EXISTS，菜单按 menu_code 定位，不写死 sys_menu 主键
-- ============================================================

SET NAMES utf8mb4;

-- ------------------------------------------------------------
-- 0) 依赖自检：只报状态不中断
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
    SELECT 3, '采购管理目录（menu_code = purchase）',
           IF(EXISTS(SELECT 1 FROM sys_menu WHERE menu_code = 'purchase' AND deleted = 0),
              'OK', 'MISSING：补货建议菜单没有父级，路由不会注册')
    UNION ALL
    SELECT 4, '角色 1 与 2（超级管理员 / 采购运营）',
           IF((SELECT COUNT(*) FROM sys_role WHERE id IN (1, 2) AND deleted = 0) = 2,
              'OK', 'MISSING：第 3 节的角色授权不会生效')
    UNION ALL
    SELECT 5, '销售、库存、收货与采购明细表（生成任务取数依赖）',
           IF((SELECT COUNT(*) FROM information_schema.TABLES
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME IN ('sale_order', 'sale_order_item', 'sale_return_order', 'sale_return_item',
                                     'wms_inventory', 'purchase_order', 'purchase_order_item', 'receiving_item',
                                     'receiving_record', 'purchase_order_fulfillment',
                                     'product_supplier_binding')) = 11,
              'OK', 'MISSING：先补齐 2026-11-18 至 2026-11-30 的 WMS 与销售期次脚本')
    UNION ALL
    SELECT 6, 'ai_task_log 表（建议行只引用它的主键）',
           IF(EXISTS(SELECT 1 FROM information_schema.TABLES
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ai_task_log'),
              'OK', 'MISSING：先执行 2026-12-04-ai-foundation.sql，生成任务会写不进审计行')
    UNION ALL
    SELECT 7, '补货建议菜单是否被逻辑删除（menu_code = replenishment）',
           IF(EXISTS(SELECT 1 FROM sys_menu WHERE deleted = 1 AND menu_code = 'replenishment'),
              'EXISTS：uk_menu_code 会吞掉重建，第 2 节已就地复活', '无')
) d ORDER BY ord;

-- ------------------------------------------------------------
-- 1) 表结构
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `replenishment_policy` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '策略ID',
  `scope_type` tinyint NOT NULL DEFAULT 0 COMMENT '范围类型：0-全局 1-门店 2-分类 3-商品',
  `scope_id` bigint NOT NULL DEFAULT 0 COMMENT '范围ID：全局固定为 0，其余为门店/分类/商品ID',
  `lookback_days` int NOT NULL DEFAULT 28 COMMENT '销售回溯天数（按日历天摊日均）',
  `review_days` int NOT NULL DEFAULT 7 COMMENT '补货复核周期（天）',
  `service_level` decimal(5, 2) NOT NULL DEFAULT 90.00 COMMENT '目标服务水平（%）：90 取 Z=1.28，95 取 Z=1.65',
  `min_order_qty` decimal(10, 2) NULL DEFAULT NULL COMMENT '最小起订量，空表示按整件向上取整',
  `ignore_cooldown_days` int NOT NULL DEFAULT 7 COMMENT '忽略后的冷却天数，命中冷却期内不再生成',
  `enabled` tinyint NOT NULL DEFAULT 1 COMMENT '是否启用：1-启用 0-停用',
  `remark` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '备注',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_policy_scope` (`scope_type` ASC, `scope_id` ASC, (IF(`deleted` = 0, 0, NULL))) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '补货策略表';

CREATE TABLE IF NOT EXISTS `replenishment_suggestion` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '建议ID',
  `as_of_date` date NOT NULL COMMENT '计算基准日',
  `store_id` bigint NOT NULL COMMENT '门店ID',
  `product_id` bigint NOT NULL COMMENT '商品ID',
  `avg_daily_qty` decimal(10, 4) NULL DEFAULT NULL COMMENT '日均净需求',
  `daily_stddev` decimal(10, 4) NULL DEFAULT NULL COMMENT '日净需求标准差（含零销售日）',
  `lead_days` int NULL DEFAULT NULL COMMENT '供货周期（天）',
  `available_qty` decimal(10, 2) NULL DEFAULT NULL COMMENT '可用库存 = quantity - locked_qty',
  `pending_recv_qty` decimal(10, 2) NULL DEFAULT NULL COMMENT '待到货 = 采购数量 - 累计实收',
  `received_qty` decimal(10, 2) NULL DEFAULT NULL COMMENT '期间已收合格量 = Σ(实收 - 破损)，只作展示',
  `damaged_qty` decimal(10, 2) NULL DEFAULT NULL COMMENT '期间破损数量，只作损耗提示',
  `safety_qty` decimal(10, 4) NULL DEFAULT NULL COMMENT '安全库存',
  `suggested_qty` decimal(10, 2) NULL DEFAULT NULL COMMENT '建议补货量，已按最小起订量取整',
  `status` tinyint NOT NULL DEFAULT 1 COMMENT '状态：0-数据不足 1-待处理 2-已采纳 3-已忽略',
  `ignore_time` datetime NULL DEFAULT NULL COMMENT '忽略动作发生时间，仅忽略时写入',
  `ignored_until` date NULL DEFAULT NULL COMMENT '忽略冷却到期日，判定只看这一列',
  `reason` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '模型依据，仅管理端下发',
  `request_id` bigint NULL DEFAULT NULL COMMENT '采纳后生成的要货单ID',
  `ai_task_id` bigint NULL DEFAULT NULL COMMENT '本批建议共用的 ai_task_log 行ID',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_suggestion_day` (`as_of_date` ASC, `store_id` ASC, `product_id` ASC,
      (IF(`deleted` = 0, 0, NULL))) USING BTREE,
  -- 生成任务一次取回全部仍在冷却的行（status=3 且 ignored_until > 基准日），不带门店条件，
  -- 所以这两列要挨在一起；表按天累积，缺索引就是每天一次越来越大的全表扫
  INDEX `idx_cooldown` (`status` ASC, `ignored_until` ASC) USING BTREE,
  INDEX `idx_store_status` (`store_id` ASC, `status` ASC, `as_of_date` ASC) USING BTREE,
  INDEX `idx_ai_task` (`ai_task_id` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '补货建议表';

-- ------------------------------------------------------------
-- 2) 菜单：采购管理 → 补货建议，以及生成/忽略/策略三个动作码
-- ------------------------------------------------------------
UPDATE `sys_menu` SET deleted = 0, status = '0', update_time = NOW()
WHERE `menu_code` = 'replenishment' AND deleted = 1;

SET @purchase_dir_id = (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'purchase' AND deleted = 0 LIMIT 1);
SELECT IF(@purchase_dir_id IS NULL,
          'SKIP：采购管理目录不存在，补货建议菜单未写入',
          CONCAT('OK：采购管理目录 menu_id = ', @purchase_dir_id)) AS step_2_parent_check;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @purchase_dir_id, '补货建议', 'replenishment', 'menu', NULL, 'Refresh', '/replenishment',
       'replenishment/index', 'replenishment:view', 5, '0', '0', '按销售与库存生成的门店补货建议', NOW(), NOW(), 0
FROM DUAL WHERE @purchase_dir_id IS NOT NULL;

UPDATE `sys_menu`
SET parent_id = IFNULL(@purchase_dir_id, parent_id), menu_name = '补货建议', menu_type = 'menu', icon = 'Refresh',
    path = '/replenishment', component = 'replenishment/index', permission = 'replenishment:view', sort_order = 5,
    visible = '0', status = '0', remark = '按销售与库存生成的门店补货建议', deleted = 0, update_time = NOW()
WHERE `menu_code` = 'replenishment';

SET @replenishment_id = (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'replenishment' AND deleted = 0 LIMIT 1);

-- uk_menu_code 不含 deleted：曾被逻辑删除的动作码仍占着键，INSERT IGNORE 会被吞掉，
-- 所以先就地复活并重新挂到本页，再补新增
UPDATE `sys_menu`
SET parent_id = IFNULL(@replenishment_id, parent_id), menu_type = 'button', visible = '1',
    status = '0', deleted = 0, update_time = NOW()
WHERE `menu_code` IN ('replenishment_generate', 'replenishment_ignore', 'replenishment_policy');

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @replenishment_id, '生成建议', 'replenishment_generate', 'button', NULL, NULL, NULL, NULL,
       'replenishment:generate', 10, '1', '0', '补货建议-手动生成', NOW(), NOW(), 0
FROM DUAL WHERE @replenishment_id IS NOT NULL;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @replenishment_id, '忽略建议', 'replenishment_ignore', 'button', NULL, NULL, NULL, NULL,
       'replenishment:ignore', 20, '1', '0', '补货建议-忽略单行并进入冷却', NOW(), NOW(), 0
FROM DUAL WHERE @replenishment_id IS NOT NULL;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @replenishment_id, '维护策略', 'replenishment_policy', 'button', NULL, NULL, NULL, NULL,
       'replenishment:policy', 30, '1', '0', '补货策略-新增/编辑/启停用', NOW(), NOW(), 0
FROM DUAL WHERE @replenishment_id IS NOT NULL;

-- ------------------------------------------------------------
-- 3) 授权：超级管理员与采购运营
-- ------------------------------------------------------------
INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT r.id, m.id FROM `sys_role` r
JOIN `sys_menu` m ON m.deleted = 0
 AND m.`menu_code` IN ('replenishment', 'replenishment_generate', 'replenishment_ignore', 'replenishment_policy')
WHERE r.id IN (1, 2);

-- ------------------------------------------------------------
-- 4) 全局默认策略：范围 0/0，参数与服务层缺省值一致
-- ------------------------------------------------------------
UPDATE `replenishment_policy` SET deleted = 0, update_time = NOW()
WHERE `scope_type` = 0 AND `scope_id` = 0 AND deleted = 1;

INSERT IGNORE INTO `replenishment_policy`
    (`scope_type`, `scope_id`, `lookback_days`, `review_days`, `service_level`, `min_order_qty`,
     `ignore_cooldown_days`, `enabled`, `remark`, `create_time`, `update_time`, `deleted`)
VALUES (0, 0, 28, 7, 90.00, NULL, 7, 1, '全局默认策略', NOW(), NOW(), 0);

-- ------------------------------------------------------------
-- 5) 落库结果自检
-- ------------------------------------------------------------
SELECT '补货策略表' AS item,
       IF(EXISTS(SELECT 1 FROM information_schema.TABLES
                  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'replenishment_policy'),
          'OK', 'MISSING：重跑第 1 节') AS status
UNION ALL
SELECT '补货建议表',
       IF(EXISTS(SELECT 1 FROM information_schema.TABLES
                  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'replenishment_suggestion'),
          'OK', 'MISSING：重跑第 1 节')
UNION ALL
SELECT '补货建议菜单（应为 1）',
       IF((SELECT COUNT(*) FROM `sys_menu` WHERE `menu_code` = 'replenishment' AND deleted = 0) = 1,
          'OK', '重跑第 2 节')
UNION ALL
SELECT '动作码（应为 3）',
       IF((SELECT COUNT(*) FROM `sys_menu`
            WHERE `menu_code` IN ('replenishment_generate', 'replenishment_ignore', 'replenishment_policy')
              AND deleted = 0) = 3,
          'OK', '重跑第 2 节')
UNION ALL
SELECT '菜单权限码（应为 replenishment:view）',
       IF(IFNULL((SELECT `permission` FROM `sys_menu` WHERE `menu_code` = 'replenishment'
                   AND deleted = 0 LIMIT 1), '') = 'replenishment:view',
          'OK', '重跑第 2 节')
UNION ALL
SELECT '授权角色（应为 2 个角色 × 4 个菜单 = 8 行）',
       IF((SELECT COUNT(*) FROM `sys_role_menu` rm
            JOIN `sys_menu` m ON m.id = rm.menu_id AND m.deleted = 0
           WHERE m.`menu_code` IN ('replenishment', 'replenishment_generate', 'replenishment_ignore',
                                    'replenishment_policy')
             AND rm.role_id IN (1, 2)) = 8,
          'OK', '检查角色 1/2 与第 2 节菜单是否都存在')
UNION ALL
SELECT '全局默认策略（应为 1）',
       IF((SELECT COUNT(*) FROM `replenishment_policy`
            WHERE `scope_type` = 0 AND `scope_id` = 0 AND deleted = 0) = 1,
          'OK', '重跑第 4 节');
