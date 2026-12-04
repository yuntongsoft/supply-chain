-- ============================================================
-- AI 基座（AI-0）：模型注册表、调用审计表、两个系统参数与 AI 管理菜单
--   1) ai_model：管理员登记的模型连接信息，密钥只存 AES-GCM 密文
--   2) ai_task_log：每次起草/拦截/采纳的审计行，§7 采纳率与修改率的唯一来源
--   3) sys_config 键 ai_global_enabled（唯一总闸）、ai_llm_disabled_tasks（环节级收紧）
--   4) 菜单 system_ai 挂在系统管理下，按钮 system_ai_edit / system_ai_test
-- 脚本幂等：建表 IF NOT EXISTS，菜单按 menu_code、参数按 config_key 定位，不写死主键
--
-- 约定：
--   - 不预置模型行：端点示例只在管理页给已验证的一组，出厂塞一个不可用的默认模型
--     会让「已开启但未就绪」在现场看起来是同一个状态。
--   - ai_task_log 只存摘要与计数，不存业务原文：input_digest / payload_digest 是哈希，
--     prompt_chars / reply_chars 是长度，draft_values 只装结构化引用（ID 与数量）。
--   - status=0 的串联行由业务事务插入，AI 执行完成后被更新为 1 或 4；
--     (task_type, biz_type, biz_id) 上的索引供串联去重，(status, trigger_type, create_time)
--     供兜底任务扫超过阈值的待执行行。
--   - error_msg 存 AiErrorCode 枚举名（固定值域供指标分组），给人看的那句进 error_detail。
--   - 总开关默认 '0'：本脚本只把 AI 能力接进来，开不开由管理员在现场决定。
-- ============================================================

-- 本机 mysql.exe 的会话字符集会协商成 gbk，中文种子不经这行会以 gbk 解释 UTF-8 字节而写坏
SET NAMES utf8mb4;

-- ------------------------------------------------------------
-- 0) 依赖自检：sys_config / sys_menu / 角色先确认，缺项时后面的种子段会被跳过
-- ------------------------------------------------------------
SELECT dependency, status FROM (
    SELECT 1 AS ord, 'sys_config 与 sys_menu 表' AS dependency,
           IF((SELECT COUNT(*) FROM information_schema.TABLES
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME IN ('sys_config', 'sys_menu')) = 2,
              'OK', 'MISSING：先执行 supply_chain.sql 基线') AS status
    UNION ALL
    SELECT 2, 'sys_config 的 config_key 唯一索引（幂等种子依赖它）',
           IF(EXISTS(SELECT 1 FROM information_schema.STATISTICS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_config'
                  AND INDEX_NAME = 'uk_config_key'),
              'OK', 'MISSING：先执行 2026-11-05-rbac-index-password.sql')
    UNION ALL
    SELECT 3, '系统管理目录（menu_code = system）',
           IF(EXISTS(SELECT 1 FROM sys_menu WHERE menu_code = 'system' AND deleted = 0),
              'OK', 'MISSING：第 4 节的菜单父级取不到，AI 管理页不会注册路由')
    UNION ALL
    SELECT 4, '角色 1 与 2（超级管理员 / 采购运营）',
           IF((SELECT COUNT(*) FROM sys_role WHERE id IN (1, 2) AND deleted = 0) = 2,
              'OK', 'MISSING：第 4 节的角色授权不会生效')
    UNION ALL
    SELECT 5, 'AI 菜单是否被逻辑删除（menu_code = system_ai）',
           IF(EXISTS(SELECT 1 FROM sys_menu WHERE deleted = 1 AND menu_code = 'system_ai'),
              'EXISTS：uk_menu_code 会吞掉重建，第 4 节已就地复活', '无')
) d ORDER BY ord;

-- ------------------------------------------------------------
-- 1) ai_model：模型注册表
--    sensitivity_level 是该模型允许上送的最高分级，新增一律从 1 起，
--    要放开到 S2（价格/成本）只能由管理员显式调整。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `ai_model` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '模型ID',
  `model_name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '展示名，如「本地 Qwen2.5-14B」',
  `provider` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL DEFAULT 'openaiCompatible' COMMENT '实现类型：openaiCompatible / ollama / 其他 OpenAI 兼容',
  `endpoint_type` tinyint NOT NULL DEFAULT 1 COMMENT '接入类型：0-本地/内网 1-国内云 2-海外云，决定 base_url 协议校验与脱敏默认',
  `base_url` varchar(300) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '基址，保存时已剥离端点后缀与尾斜杠；请求目标即该值',
  `api_key_cipher` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '密钥 AES-GCM 密文（v1: 前缀），只写不回显',
  `model_id` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '传给接口的实际模型标识',
  `capability` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL DEFAULT 'chat' COMMENT '能力位，逗号分隔：chat、vision',
  `supports_json_mode` tinyint NOT NULL DEFAULT 0 COMMENT '是否支持 response_format=json_object：0-否 1-是，由连通测试探测',
  `sensitivity_level` tinyint NOT NULL DEFAULT 1 COMMENT '允许上送的最高数据分级：1-内部 2-商业敏感',
  `max_tokens` int NULL DEFAULT NULL COMMENT '单次回复上限，为空用模型默认',
  `timeout_ms` int NOT NULL DEFAULT 0 COMMENT '单次请求超时，0 表示沿用 ai.default-timeout-ms',
  `temperature` decimal(3, 2) NULL DEFAULT NULL COMMENT '采样温度，为空用 provider 默认',
  `priority` int NOT NULL DEFAULT 100 COMMENT '同能力下的选用顺序，越小越先',
  `status` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL DEFAULT '1' COMMENT '状态：0-启用 1-停用，新增默认停用（连通测试通过后才允许启用）',
  `is_default` tinyint NOT NULL DEFAULT 0 COMMENT '是否默认模型：0-否 1-是，文本与视觉各只有一个',
  `last_test_status` tinyint NOT NULL DEFAULT 0 COMMENT '连通测试：0-未测试 1-通过 2-失败',
  `last_test_time` datetime NULL DEFAULT NULL COMMENT '最近一次连通测试时间',
  `last_test_msg` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '测试结论，已先替换明文密钥再脱敏再截断',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT '备注',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_status_priority`(`status` ASC, `deleted` ASC, `priority` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = 'AI 模型注册表' ROW_FORMAT = DYNAMIC;

-- ------------------------------------------------------------
-- 2) ai_task_log：AI 调用审计
--    一次调用一行；批量场景（补货）按门店一行，单行建议状态另存业务表。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `ai_task_log` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '任务ID，提交接口 aiTaskId 即此值',
  `task_type` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '环节标识：quote_ocr、bid_evaluation、replenishment …',
  `biz_type` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '业务单据类型，如 inquiry_order、purchase_request',
  `biz_id` bigint NULL DEFAULT NULL COMMENT '业务对象ID，与 biz_type 组合定位本次起草针对的单据',
  `store_id` bigint NULL DEFAULT NULL COMMENT '门店范围，按门店出建议时使用',
  `supplier_id` bigint NULL DEFAULT NULL COMMENT '供应商范围，报价识别按供应商隔离',
  `end_code` varchar(16) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL DEFAULT 'admin' COMMENT '发起端：admin/store/supplier，决定入站隐词口径',
  `need_level` tinyint NOT NULL DEFAULT 1 COMMENT '本次声明的数据分级：1-内部 2-商业敏感',
  `model_id` bigint NULL DEFAULT NULL COMMENT 'ai_model.id，未外呼的行为空',
  `model` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '当时的模型显示名快照，改名或删行后历史仍可读',
  `prompt_version` varchar(16) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '提示词版本，定位是哪版提示词',
  `sanitizer_version` varchar(16) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '脱敏规则版本',
  `trigger_type` tinyint NOT NULL DEFAULT 0 COMMENT '触发方式：0-手动点击 1-定时批量 2-上游串联',
  `status` tinyint NOT NULL DEFAULT 0 COMMENT '状态：0-待执行/生成中 1-已生成 2-已采纳 3-已忽略 4-失败或跳过',
  `confidence` decimal(4, 3) NULL DEFAULT NULL COMMENT '模型置信度，统一落在 0~1',
  `input_digest` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '输入摘要，仅供重复点击去重，不参与跨表关联',
  `payload_digest` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '脱敏后实际出境载荷的摘要',
  `masked_chars` int NOT NULL DEFAULT 0 COMMENT '被打掉的字符数',
  `blocked_fields` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '被剔除的字段与命中类型（FIELD:/LEVEL:/PII:/SCAN:/OUT:）',
  `prompt_chars` int NOT NULL DEFAULT 0 COMMENT '上送文本长度，不存原文',
  `reply_chars` int NOT NULL DEFAULT 0 COMMENT '回复文本长度，不存原文',
  `duration_ms` bigint NOT NULL DEFAULT 0 COMMENT '外呼耗时（含重试），未外呼的行记 0',
  `token_input` int NULL DEFAULT NULL COMMENT '输入 token 用量',
  `token_output` int NULL DEFAULT NULL COMMENT '输出 token 用量',
  `adopted_by` bigint NULL DEFAULT NULL COMMENT '采纳人，仅首次回写填入',
  `adopted_time` datetime NULL DEFAULT NULL COMMENT '采纳时间',
  `error_msg` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT 'AiErrorCode 枚举名，固定值域供指标分组',
  `error_detail` varchar(1000) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '给人看的结论句，写入前按列宽截断',
  `draft_values` text CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL COMMENT '结构化引用 JSON（推荐的 ID、明细键、门店与数量），不复制金额与自由文本',
  `rationale` text CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL COMMENT '模型依据文本，过完入站过滤才写，仅管理端下发',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_task_biz`(`task_type` ASC, `biz_type` ASC, `biz_id` ASC, `status` ASC) USING BTREE,
  INDEX `idx_pending`(`status` ASC, `trigger_type` ASC, `create_time` ASC) USING BTREE,
  INDEX `idx_store_time`(`store_id` ASC, `task_type` ASC, `create_time` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = 'AI 调用审计表' ROW_FORMAT = DYNAMIC;

-- ------------------------------------------------------------
-- 3) 系统参数种子：唯一总闸 + 环节级收紧
--    uk_config_key 不含 deleted 表达式，被逻辑删除的旧行仍占用键，先 UPDATE 复活再 INSERT。
--    出厂值：总闸关、环节一个都不收紧。
-- ------------------------------------------------------------
UPDATE `sys_config` SET deleted = 0, status = '0', update_time = NOW()
WHERE `config_key` IN ('ai_global_enabled', 'ai_llm_disabled_tasks') AND deleted = 1;

INSERT IGNORE INTO `sys_config`
    (`config_key`, `config_value`, `config_name`, `config_group`, `is_system`, `remark`, `status`,
     `create_time`, `update_time`, `deleted`)
SELECT 'ai_global_enabled', '0', 'AI 起草总开关', 'system', '1',
       '唯一开闸：1-开启 0-关闭。关闭后不发起任何外呼，已生成的草稿保留不删', '0', NOW(), NOW(), 0;

INSERT IGNORE INTO `sys_config`
    (`config_key`, `config_value`, `config_name`, `config_group`, `is_system`, `remark`, `status`,
     `create_time`, `update_time`, `deleted`)
SELECT 'ai_llm_disabled_tasks', '', 'AI 环节级关闭清单', 'system', '1',
       '逗号分隔 task_type，只能在总闸之上收紧；纯规则环节写进来会被保存拒绝', '0', NOW(), NOW(), 0;

UPDATE `sys_config`
SET config_name = 'AI 起草总开关', config_group = 'system', is_system = '1', status = '0', deleted = 0,
    remark = '唯一开闸：1-开启 0-关闭。关闭后不发起任何外呼，已生成的草稿保留不删', update_time = NOW()
WHERE `config_key` = 'ai_global_enabled';

UPDATE `sys_config`
SET config_name = 'AI 环节级关闭清单', config_group = 'system', is_system = '1', status = '0', deleted = 0,
    remark = '逗号分隔 task_type，只能在总闸之上收紧；纯规则环节写进来会被保存拒绝', update_time = NOW()
WHERE `config_key` = 'ai_llm_disabled_tasks';

-- ------------------------------------------------------------
-- 4) 菜单与授权：系统管理下的「AI 管理」页 + 两个按钮动作码
--    总开关与环节勾选走 PUT /api/admin/ai/settings（system:ai:edit），一次请求写两行，
--    不复用 /system/config/update：分两次保存会留下「总闸已开、环节串保存失败」的半套状态。
--    页面组件 src/views/system/ai.vue 与本脚本同批交付，单独跑菜单段会出现点开 404 的入口。
-- ------------------------------------------------------------
UPDATE `sys_menu` SET deleted = 0, status = '0', update_time = NOW()
WHERE `menu_code` IN ('system_ai', 'system_ai_edit', 'system_ai_test') AND deleted = 1;

SET @system_dir_id = (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'system' AND deleted = 0 LIMIT 1);
SELECT IF(@system_dir_id IS NULL,
          'SKIP：系统管理目录不存在，AI 管理菜单未写入',
          CONCAT('OK：系统管理目录 menu_id = ', @system_dir_id)) AS step_4_parent_check;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @system_dir_id, 'AI 管理', 'system_ai', 'menu', NULL, 'Cpu', '/system/ai', 'system/ai', 'system:ai:view',
       11, '0', '0', 'AI 总开关、模型注册与连通测试', NOW(), NOW(), 0
FROM DUAL WHERE @system_dir_id IS NOT NULL;

UPDATE `sys_menu`
SET parent_id = IFNULL(@system_dir_id, parent_id), menu_name = 'AI 管理', menu_type = 'menu', icon = 'Cpu',
    path = '/system/ai', component = 'system/ai', permission = 'system:ai:view', sort_order = 11,
    visible = '0', status = '0', remark = 'AI 总开关、模型注册与连通测试', deleted = 0, update_time = NOW()
WHERE `menu_code` = 'system_ai';

SET @ai_menu_id = (SELECT `id` FROM `sys_menu` WHERE `menu_code` = 'system_ai' AND deleted = 0 LIMIT 1);

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @ai_menu_id, '维护模型', 'system_ai_edit', 'button', NULL, NULL, NULL, NULL, 'system:ai:edit',
       1, '1', '0', 'AI 管理-新增/编辑/启停/设为默认/删除模型', NOW(), NOW(), 0
FROM DUAL WHERE @ai_menu_id IS NOT NULL;

INSERT IGNORE INTO `sys_menu`
    (`parent_id`, `menu_name`, `menu_code`, `menu_type`, `module`, `icon`, `path`, `component`, `permission`,
     `sort_order`, `visible`, `status`, `remark`, `create_time`, `update_time`, `deleted`)
SELECT @ai_menu_id, '连通测试', 'system_ai_test', 'button', NULL, NULL, NULL, NULL, 'system:ai:test',
       2, '1', '0', 'AI 管理-发送固定探针并回写测试结果，不受总开关约束', NOW(), NOW(), 0
FROM DUAL WHERE @ai_menu_id IS NOT NULL;

UPDATE `sys_menu`
SET parent_id = IFNULL(@ai_menu_id, parent_id), menu_name = '维护模型', menu_type = 'button', path = NULL,
    component = NULL, permission = 'system:ai:edit', sort_order = 1, visible = '1', status = '0',
    remark = 'AI 管理-新增/编辑/启停/设为默认/删除模型', deleted = 0, update_time = NOW()
WHERE `menu_code` = 'system_ai_edit' AND @ai_menu_id IS NOT NULL;

UPDATE `sys_menu`
SET parent_id = IFNULL(@ai_menu_id, parent_id), menu_name = '连通测试', menu_type = 'button', path = NULL,
    component = NULL, permission = 'system:ai:test', sort_order = 2, visible = '1', status = '0',
    remark = 'AI 管理-发送固定探针并回写测试结果，不受总开关约束', deleted = 0, update_time = NOW()
WHERE `menu_code` = 'system_ai_test' AND @ai_menu_id IS NOT NULL;

-- 只授权超级管理员与采购运营；门店与供应商端不开放模型配置入口
INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT r.id, m.id FROM `sys_role` r
JOIN `sys_menu` m ON m.deleted = 0
    AND m.`menu_code` IN ('system_ai', 'system_ai_edit', 'system_ai_test')
WHERE r.id IN (1, 2);

-- ------------------------------------------------------------
-- 5) 落库结果自检
-- ------------------------------------------------------------
SELECT 'AI 表数量（应为 2）' AS item,
       (SELECT COUNT(*) FROM information_schema.TABLES
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME IN ('ai_model', 'ai_task_log')) AS cnt,
       IF((SELECT COUNT(*) FROM information_schema.TABLES
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME IN ('ai_model', 'ai_task_log')) = 2,
          'OK', '重跑第 1、2 节') AS status
UNION ALL
SELECT '两个 AI 参数键各一行',
       (SELECT COUNT(*) FROM `sys_config`
         WHERE `config_key` IN ('ai_global_enabled', 'ai_llm_disabled_tasks') AND deleted = 0),
       IF((SELECT COUNT(*) FROM `sys_config`
             WHERE `config_key` IN ('ai_global_enabled', 'ai_llm_disabled_tasks') AND deleted = 0) = 2,
          'OK', '检查 uk_config_key 是否被逻辑删除的旧行占用')
UNION ALL
SELECT '总开关出厂值（应为 0）',
       IFNULL((SELECT `config_value` FROM `sys_config`
                WHERE `config_key` = 'ai_global_enabled' AND deleted = 0 LIMIT 1), '缺失'),
       IF(IFNULL((SELECT `config_value` FROM `sys_config`
                   WHERE `config_key` = 'ai_global_enabled' AND deleted = 0 LIMIT 1), '') = '0',
          'OK', '现场已手工开启，保持原值')
UNION ALL
SELECT 'AI 菜单数量（应为 3）',
       (SELECT COUNT(*) FROM `sys_menu`
         WHERE `menu_code` IN ('system_ai', 'system_ai_edit', 'system_ai_test') AND deleted = 0),
       IF((SELECT COUNT(*) FROM `sys_menu`
             WHERE `menu_code` IN ('system_ai', 'system_ai_edit', 'system_ai_test') AND deleted = 0) = 3,
          'OK', '重跑第 4 节')
UNION ALL
SELECT 'AI 菜单授权角色（应为 6 行）',
       (SELECT COUNT(*) FROM `sys_role_menu` rm
         JOIN `sys_menu` m ON m.id = rm.menu_id AND m.deleted = 0
        WHERE m.`menu_code` IN ('system_ai', 'system_ai_edit', 'system_ai_test') AND rm.role_id IN (1, 2)),
       IF((SELECT COUNT(*) FROM `sys_role_menu` rm
             JOIN `sys_menu` m ON m.id = rm.menu_id AND m.deleted = 0
            WHERE m.`menu_code` IN ('system_ai', 'system_ai_edit', 'system_ai_test') AND rm.role_id IN (1, 2)) = 6,
          'OK', '检查角色 1/2 是否存在')
UNION ALL
SELECT 'ai_model 出厂行数（应为 0，由管理员登记）',
       (SELECT COUNT(*) FROM `ai_model` WHERE deleted = 0),
       IF((SELECT COUNT(*) FROM `ai_model` WHERE deleted = 0) = 0, 'OK', '已登记模型，保持原样');
