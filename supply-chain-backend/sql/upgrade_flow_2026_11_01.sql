-- --------------------------------------------
-- 询价/采购流程补齐升级脚本（2026-11-01）
-- 作用：
--   1) quote_item 增加采购单价、实际供货数量字段
--   2) purchase_order 增加配送模式、越库标识字段
--   3) purchase_order_item 增加实际发货数量字段
-- 说明：幂等，可重复执行
-- --------------------------------------------

SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `quote_item` ADD COLUMN `purchase_price` decimal(10, 2) NULL DEFAULT NULL COMMENT ''采购单价（中标后总部核定）'' AFTER `warranty`',
    'SELECT 1')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'quote_item' AND COLUMN_NAME = 'purchase_price'
);
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `quote_item` ADD COLUMN `actual_supply_quantity` decimal(10, 2) NULL DEFAULT NULL COMMENT ''实际供货数量'' AFTER `purchase_price`',
    'SELECT 1')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'quote_item' AND COLUMN_NAME = 'actual_supply_quantity'
);
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `purchase_order` ADD COLUMN `delivery_mode` tinyint NULL DEFAULT 0 COMMENT ''配送模式: 0-直配 1-集采集配''',
    'SELECT 1')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_order' AND COLUMN_NAME = 'delivery_mode'
);
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `purchase_order` ADD COLUMN `cross_dock` tinyint NULL DEFAULT 0 COMMENT ''是否越库分拣: 0-否 1-是''',
    'SELECT 1')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_order' AND COLUMN_NAME = 'cross_dock'
);
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `purchase_order_item` ADD COLUMN `actual_shipped_quantity` decimal(10, 2) NULL DEFAULT NULL COMMENT ''实际发货数量''',
    'SELECT 1')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_order_item' AND COLUMN_NAME = 'actual_shipped_quantity'
);
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
