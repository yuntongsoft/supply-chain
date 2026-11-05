-- --------------------------------------------
-- 操作日志内容字段扩容脚本（2026-11-05）
-- 作用：
--   sys_log.operation_content 由 varchar(500) 改为 text。
-- 背景：
--   切面会把注解描述与请求参数拼成一段内容，其中参数已截到 500 字符，
--   再拼接“描述 | 参数: ”后整体超过 500，插入会因超长失败；
--   saveAsync 吞掉异常后表现为操作日志静默丢失。
--   日志内容属自由文本，改用 text 避免后续再次扩列。
-- 说明：幂等，可重复执行
-- --------------------------------------------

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
