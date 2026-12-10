-- ============================================================
-- P0 精度口径统一：单价列一律 decimal(12, 4)，金额列一律 decimal(14, 2)
--   1) 14 个单价 / 成本单价列由 10,2 或 10,4 加宽到 12,4
--   2) 16 个金额列由 12,2 或 10,2 加宽到 14,2
-- 全部只加宽、不收窄：现有值一位不动，改的只是列元数据。
-- 脚本幂等：每列先查 information_schema，列不存在或已是目标类型时输出 SKIP。
--
-- 为什么必须动单价（不是审美问题，是算不平）：
--   - purchase_order_item.unit_price 只有 2 位，ReceivingInboundSupport 把它原值当
--     成本单价写进库存流水，2 位截断值进入移动加权均价 → 销售成本 → 毛利，误差会
--     随每次入库加权进均价里，事后无法从单据还原。
--   - 报价与采购的小计按 4 位单价算出后落库，单价列本身被 MySQL 舍成 2 位，
--     「存储单价 × 数量 ≠ 已落库金额」，报表侧无法自证，对账要人肉重算。
--   - 销售侧 sale_order_item.sale_price、sale_return_item.refund_price 已经是 12,4，
--     统一到 12,4 是让全部单价列零收窄对齐；成本单价 10,4 → 12,4 同理。
--   - 数量列经全量核对已是 44 列一致 decimal(10, 2)，本脚本不动。
--
-- 执行说明：
--   - DECIMAL 精度变更在 MySQL 8 走表重建（COPY），本项目私有化低流量、表行数小，
--     单表秒级；建议在业务低峰执行，执行前留一份备份。
--   - 基线 supply_chain.sql 与各期建表脚本保持原样不改（历史迁移不重写），
--     全新库按 AGENTS.md 的顺序执行到本脚本即可得到同一口径。
--   - 第 4 节是只读证据段，不改数据：跑完看一眼不自洽行数，决定 P0-3 之后
--     是否需要单独的历史数据对齐脚本。历史单据的金额一旦改数就会破坏已出的对账，
--     所以本脚本不做任何 UPDATE。
-- ============================================================

-- ------------------------------------------------------------
-- 0) 依赖自检：缺哪张表就先补哪期，缺表时后面的列全部走 SKIP 分支
-- ------------------------------------------------------------
SELECT dependency, status FROM (
    SELECT 1 AS ord, '询价采购表 quote_item / purchase_order_item' AS dependency,
           IF((SELECT COUNT(*) FROM information_schema.TABLES
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME IN ('quote_item', 'purchase_order_item')) = 2,
              'OK', 'MISSING：先导入基线 supply_chain.sql') AS status
    UNION ALL
    SELECT 2, '仓储四表 wms_inbound_item / wms_outbound_item / wms_stocktake_item / wms_transfer_item',
           IF((SELECT COUNT(*) FROM information_schema.TABLES
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME IN ('wms_inbound_item', 'wms_outbound_item',
                                     'wms_stocktake_item', 'wms_transfer_item')) = 4,
              'OK', 'MISSING：先执行 2026-11-18 / 19 / 21 / 23 四个仓储脚本')
    UNION ALL
    SELECT 3, '成本列 wms_inventory_log.unit_cost',
           IF(EXISTS(SELECT 1 FROM information_schema.COLUMNS
                      WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory_log'
                        AND COLUMN_NAME = 'unit_cost'),
              'OK', 'MISSING：先执行 2026-11-29-wms-cost.sql')
    UNION ALL
    SELECT 4, '销售明细表 sale_order_item / sale_return_item',
           IF((SELECT COUNT(*) FROM information_schema.TABLES
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME IN ('sale_order_item', 'sale_return_item')) = 2,
              'OK', 'MISSING：先执行 2026-11-30-sales.sql')
) d ORDER BY ord;

-- ------------------------------------------------------------
-- 1) 单价 / 成本单价 → decimal(12, 4)　14 列
-- ------------------------------------------------------------

-- 1.1 product.reference_price 参考进价
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'SELECT ''SKIP：product.reference_price 不存在，先导入基线 supply_chain.sql'' AS skip_note',
    IF(MAX(COLUMN_TYPE) = 'decimal(12,4)',
      'SELECT ''SKIP：product.reference_price 已是 decimal(12,4)'' AS skip_note',
      'ALTER TABLE `product` MODIFY COLUMN `reference_price` decimal(12, 4) NULL DEFAULT NULL COMMENT ''参考进价'''))
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'product' AND COLUMN_NAME = 'reference_price');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 1.2 product_supplier_binding.supply_price 供货价
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'SELECT ''SKIP：product_supplier_binding.supply_price 不存在，先导入基线 supply_chain.sql'' AS skip_note',
    IF(MAX(COLUMN_TYPE) = 'decimal(12,4)',
      'SELECT ''SKIP：product_supplier_binding.supply_price 已是 decimal(12,4)'' AS skip_note',
      'ALTER TABLE `product_supplier_binding` MODIFY COLUMN `supply_price` decimal(12, 4) NULL DEFAULT NULL COMMENT ''供货价'''))
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'product_supplier_binding' AND COLUMN_NAME = 'supply_price');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 1.3 purchase_request_item.reference_price 要货明细参考进价
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'SELECT ''SKIP：purchase_request_item.reference_price 不存在，先导入基线 supply_chain.sql'' AS skip_note',
    IF(MAX(COLUMN_TYPE) = 'decimal(12,4)',
      'SELECT ''SKIP：purchase_request_item.reference_price 已是 decimal(12,4)'' AS skip_note',
      'ALTER TABLE `purchase_request_item` MODIFY COLUMN `reference_price` decimal(12, 4) NULL DEFAULT NULL COMMENT ''参考进价'''))
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_request_item' AND COLUMN_NAME = 'reference_price');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 1.4 quote_item.unit_price 报价单价
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'SELECT ''SKIP：quote_item.unit_price 不存在，先导入基线 supply_chain.sql'' AS skip_note',
    IF(MAX(COLUMN_TYPE) = 'decimal(12,4)',
      'SELECT ''SKIP：quote_item.unit_price 已是 decimal(12,4)'' AS skip_note',
      'ALTER TABLE `quote_item` MODIFY COLUMN `unit_price` decimal(12, 4) NULL DEFAULT NULL COMMENT ''报价单价'''))
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'quote_item' AND COLUMN_NAME = 'unit_price');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 1.5 quote_item.purchase_price 中标后核定的采购单价
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'SELECT ''SKIP：quote_item.purchase_price 不存在，先执行 2026-11-01-quote-purchase-fields.sql'' AS skip_note',
    IF(MAX(COLUMN_TYPE) = 'decimal(12,4)',
      'SELECT ''SKIP：quote_item.purchase_price 已是 decimal(12,4)'' AS skip_note',
      'ALTER TABLE `quote_item` MODIFY COLUMN `purchase_price` decimal(12, 4) NULL DEFAULT NULL COMMENT ''采购单价（中标后总部核定）'''))
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'quote_item' AND COLUMN_NAME = 'purchase_price');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 1.6 purchase_order_item.unit_price 采购单价（成本链路的上游，本次缺陷的主因）
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'SELECT ''SKIP：purchase_order_item.unit_price 不存在，先导入基线 supply_chain.sql'' AS skip_note',
    IF(MAX(COLUMN_TYPE) = 'decimal(12,4)',
      'SELECT ''SKIP：purchase_order_item.unit_price 已是 decimal(12,4)'' AS skip_note',
      'ALTER TABLE `purchase_order_item` MODIFY COLUMN `unit_price` decimal(12, 4) NULL DEFAULT NULL COMMENT ''采购单价'''))
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_order_item' AND COLUMN_NAME = 'unit_price');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 1.7 wms_inbound_item.unit_price 入库单价
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'SELECT ''SKIP：wms_inbound_item.unit_price 不存在，先执行 2026-11-18-wms-inbound-inventory.sql'' AS skip_note',
    IF(MAX(COLUMN_TYPE) = 'decimal(12,4)',
      'SELECT ''SKIP：wms_inbound_item.unit_price 已是 decimal(12,4)'' AS skip_note',
      'ALTER TABLE `wms_inbound_item` MODIFY COLUMN `unit_price` decimal(12, 4) NULL DEFAULT NULL COMMENT ''采购单价'''))
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inbound_item' AND COLUMN_NAME = 'unit_price');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 1.8 wms_outbound_item.unit_price 出库单价
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'SELECT ''SKIP：wms_outbound_item.unit_price 不存在，先执行 2026-11-19-wms-outbound.sql'' AS skip_note',
    IF(MAX(COLUMN_TYPE) = 'decimal(12,4)',
      'SELECT ''SKIP：wms_outbound_item.unit_price 已是 decimal(12,4)'' AS skip_note',
      'ALTER TABLE `wms_outbound_item` MODIFY COLUMN `unit_price` decimal(12, 4) NULL DEFAULT NULL COMMENT ''出库单价（按采购明细单价、登记入参单价、最近合格入库单价、商品参考成本依次取值）'''))
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_outbound_item' AND COLUMN_NAME = 'unit_price');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 1.9 wms_stocktake_item.unit_price 盘点差异估值单价
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'SELECT ''SKIP：wms_stocktake_item.unit_price 不存在，先执行 2026-11-21-wms-stocktake.sql'' AS skip_note',
    IF(MAX(COLUMN_TYPE) = 'decimal(12,4)',
      'SELECT ''SKIP：wms_stocktake_item.unit_price 已是 decimal(12,4)'' AS skip_note',
      'ALTER TABLE `wms_stocktake_item` MODIFY COLUMN `unit_price` decimal(12, 4) NULL DEFAULT NULL COMMENT ''单价（按最近合格入库单价、商品参考成本依次取值，仅用于差异估值）'''))
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_stocktake_item' AND COLUMN_NAME = 'unit_price');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 1.10 wms_transfer_item.unit_price 调拨金额登记单价
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'SELECT ''SKIP：wms_transfer_item.unit_price 不存在，先执行 2026-11-23-wms-transfer.sql'' AS skip_note',
    IF(MAX(COLUMN_TYPE) = 'decimal(12,4)',
      'SELECT ''SKIP：wms_transfer_item.unit_price 已是 decimal(12,4)'' AS skip_note',
      'ALTER TABLE `wms_transfer_item` MODIFY COLUMN `unit_price` decimal(12, 4) NULL DEFAULT NULL COMMENT ''单价（最近合格入库价、商品参考成本依次取值，仅用于金额登记）'''))
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_transfer_item' AND COLUMN_NAME = 'unit_price');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 1.11 wms_inventory.unit_cost 库存移动加权均价
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'SELECT ''SKIP：wms_inventory.unit_cost 不存在，先执行 2026-11-18-wms-inbound-inventory.sql'' AS skip_note',
    IF(MAX(COLUMN_TYPE) = 'decimal(12,4)',
      'SELECT ''SKIP：wms_inventory.unit_cost 已是 decimal(12,4)'' AS skip_note',
      'ALTER TABLE `wms_inventory` MODIFY COLUMN `unit_cost` decimal(12, 4) NOT NULL DEFAULT 0.0000 COMMENT ''库存单位成本（移动加权平均）：入库按本次单价加权更新，出库按当前均价记账、均价不变'''))
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory' AND COLUMN_NAME = 'unit_cost');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 1.12 wms_inventory_log.unit_cost 流水成本单价快照
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'SELECT ''SKIP：wms_inventory_log.unit_cost 不存在，先执行 2026-11-29-wms-cost.sql'' AS skip_note',
    IF(MAX(COLUMN_TYPE) = 'decimal(12,4)',
      'SELECT ''SKIP：wms_inventory_log.unit_cost 已是 decimal(12,4)'' AS skip_note',
      'ALTER TABLE `wms_inventory_log` MODIFY COLUMN `unit_cost` decimal(12, 4) NOT NULL DEFAULT 0.0000 COMMENT ''成本单价：入库取入账后的移动加权均价，出库取出库前均价'''))
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inventory_log' AND COLUMN_NAME = 'unit_cost');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 1.13 sale_order_item.cost_unit 销售成本单价快照
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'SELECT ''SKIP：sale_order_item.cost_unit 不存在，先执行 2026-11-30-sales.sql'' AS skip_note',
    IF(MAX(COLUMN_TYPE) = 'decimal(12,4)',
      'SELECT ''SKIP：sale_order_item.cost_unit 已是 decimal(12,4)'' AS skip_note',
      'ALTER TABLE `sale_order_item` MODIFY COLUMN `cost_unit` decimal(12, 4) NOT NULL DEFAULT 0.0000 COMMENT ''销售成本单价：出库前移动加权均价快照'''))
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sale_order_item' AND COLUMN_NAME = 'cost_unit');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 1.14 sale_return_item.cost_unit 退货冲减成本单价
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'SELECT ''SKIP：sale_return_item.cost_unit 不存在，先执行 2026-11-30-sales.sql'' AS skip_note',
    IF(MAX(COLUMN_TYPE) = 'decimal(12,4)',
      'SELECT ''SKIP：sale_return_item.cost_unit 已是 decimal(12,4)'' AS skip_note',
      'ALTER TABLE `sale_return_item` MODIFY COLUMN `cost_unit` decimal(12, 4) NOT NULL DEFAULT 0.0000 COMMENT ''冲减成本单价，取原销售明细成本单价'''))
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sale_return_item' AND COLUMN_NAME = 'cost_unit');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ------------------------------------------------------------
-- 2) 金额 → decimal(14, 2)　16 列
-- ------------------------------------------------------------

-- 2.1 quote.total_amount
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'SELECT ''SKIP：quote.total_amount 不存在，先导入基线 supply_chain.sql'' AS skip_note',
    IF(MAX(COLUMN_TYPE) = 'decimal(14,2)',
      'SELECT ''SKIP：quote.total_amount 已是 decimal(14,2)'' AS skip_note',
      'ALTER TABLE `quote` MODIFY COLUMN `total_amount` decimal(14, 2) NULL DEFAULT NULL COMMENT ''报价总金额'''))
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'quote' AND COLUMN_NAME = 'total_amount');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2.2 quote_item.subtotal
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'SELECT ''SKIP：quote_item.subtotal 不存在，先导入基线 supply_chain.sql'' AS skip_note',
    IF(MAX(COLUMN_TYPE) = 'decimal(14,2)',
      'SELECT ''SKIP：quote_item.subtotal 已是 decimal(14,2)'' AS skip_note',
      'ALTER TABLE `quote_item` MODIFY COLUMN `subtotal` decimal(14, 2) NULL DEFAULT NULL COMMENT ''报价小计'''))
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'quote_item' AND COLUMN_NAME = 'subtotal');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2.3 purchase_order.total_amount
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'SELECT ''SKIP：purchase_order.total_amount 不存在，先导入基线 supply_chain.sql'' AS skip_note',
    IF(MAX(COLUMN_TYPE) = 'decimal(14,2)',
      'SELECT ''SKIP：purchase_order.total_amount 已是 decimal(14,2)'' AS skip_note',
      'ALTER TABLE `purchase_order` MODIFY COLUMN `total_amount` decimal(14, 2) NULL DEFAULT NULL COMMENT ''采购总金额'''))
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_order' AND COLUMN_NAME = 'total_amount');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2.4 purchase_order_item.subtotal
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'SELECT ''SKIP：purchase_order_item.subtotal 不存在，先导入基线 supply_chain.sql'' AS skip_note',
    IF(MAX(COLUMN_TYPE) = 'decimal(14,2)',
      'SELECT ''SKIP：purchase_order_item.subtotal 已是 decimal(14,2)'' AS skip_note',
      'ALTER TABLE `purchase_order_item` MODIFY COLUMN `subtotal` decimal(14, 2) NULL DEFAULT NULL COMMENT ''小计金额'''))
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_order_item' AND COLUMN_NAME = 'subtotal');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2.5 purchase_order_abnormal.refund_amount
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'SELECT ''SKIP：purchase_order_abnormal.refund_amount 不存在，先导入基线 supply_chain.sql'' AS skip_note',
    IF(MAX(COLUMN_TYPE) = 'decimal(14,2)',
      'SELECT ''SKIP：purchase_order_abnormal.refund_amount 已是 decimal(14,2)'' AS skip_note',
      'ALTER TABLE `purchase_order_abnormal` MODIFY COLUMN `refund_amount` decimal(14, 2) NULL DEFAULT 0.00 COMMENT ''退款金额'''))
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_order_abnormal' AND COLUMN_NAME = 'refund_amount');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2.6 purchase_order_abnormal.compensation_amount
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'SELECT ''SKIP：purchase_order_abnormal.compensation_amount 不存在，先导入基线 supply_chain.sql'' AS skip_note',
    IF(MAX(COLUMN_TYPE) = 'decimal(14,2)',
      'SELECT ''SKIP：purchase_order_abnormal.compensation_amount 已是 decimal(14,2)'' AS skip_note',
      'ALTER TABLE `purchase_order_abnormal` MODIFY COLUMN `compensation_amount` decimal(14, 2) NULL DEFAULT 0.00 COMMENT ''赔偿金额'''))
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'purchase_order_abnormal' AND COLUMN_NAME = 'compensation_amount');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2.7 wms_inbound_item.amount
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'SELECT ''SKIP：wms_inbound_item.amount 不存在，先执行 2026-11-18-wms-inbound-inventory.sql'' AS skip_note',
    IF(MAX(COLUMN_TYPE) = 'decimal(14,2)',
      'SELECT ''SKIP：wms_inbound_item.amount 已是 decimal(14,2)'' AS skip_note',
      'ALTER TABLE `wms_inbound_item` MODIFY COLUMN `amount` decimal(14, 2) NULL DEFAULT 0.00 COMMENT ''入库金额（合格数量*单价）'''))
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inbound_item' AND COLUMN_NAME = 'amount');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2.8 wms_inbound_order.total_amount
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'SELECT ''SKIP：wms_inbound_order.total_amount 不存在，先执行 2026-11-18-wms-inbound-inventory.sql'' AS skip_note',
    IF(MAX(COLUMN_TYPE) = 'decimal(14,2)',
      'SELECT ''SKIP：wms_inbound_order.total_amount 已是 decimal(14,2)'' AS skip_note',
      'ALTER TABLE `wms_inbound_order` MODIFY COLUMN `total_amount` decimal(14, 2) NOT NULL DEFAULT 0.00 COMMENT ''入库总金额'''))
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_inbound_order' AND COLUMN_NAME = 'total_amount');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2.9 wms_outbound_item.amount
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'SELECT ''SKIP：wms_outbound_item.amount 不存在，先执行 2026-11-19-wms-outbound.sql'' AS skip_note',
    IF(MAX(COLUMN_TYPE) = 'decimal(14,2)',
      'SELECT ''SKIP：wms_outbound_item.amount 已是 decimal(14,2)'' AS skip_note',
      'ALTER TABLE `wms_outbound_item` MODIFY COLUMN `amount` decimal(14, 2) NULL DEFAULT 0.00 COMMENT ''出库金额（出库数量*单价）'''))
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_outbound_item' AND COLUMN_NAME = 'amount');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2.10 wms_outbound_order.total_amount
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'SELECT ''SKIP：wms_outbound_order.total_amount 不存在，先执行 2026-11-19-wms-outbound.sql'' AS skip_note',
    IF(MAX(COLUMN_TYPE) = 'decimal(14,2)',
      'SELECT ''SKIP：wms_outbound_order.total_amount 已是 decimal(14,2)'' AS skip_note',
      'ALTER TABLE `wms_outbound_order` MODIFY COLUMN `total_amount` decimal(14, 2) NOT NULL DEFAULT 0.00 COMMENT ''出库总金额'''))
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_outbound_order' AND COLUMN_NAME = 'total_amount');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2.11 wms_stocktake_item.diff_amount
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'SELECT ''SKIP：wms_stocktake_item.diff_amount 不存在，先执行 2026-11-21-wms-stocktake.sql'' AS skip_note',
    IF(MAX(COLUMN_TYPE) = 'decimal(14,2)',
      'SELECT ''SKIP：wms_stocktake_item.diff_amount 已是 decimal(14,2)'' AS skip_note',
      'ALTER TABLE `wms_stocktake_item` MODIFY COLUMN `diff_amount` decimal(14, 2) NULL DEFAULT 0.00 COMMENT ''差异金额 = 差异数量 × 单价'''))
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_stocktake_item' AND COLUMN_NAME = 'diff_amount');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2.12 wms_stocktake_order.profit_amount
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'SELECT ''SKIP：wms_stocktake_order.profit_amount 不存在，先执行 2026-11-21-wms-stocktake.sql'' AS skip_note',
    IF(MAX(COLUMN_TYPE) = 'decimal(14,2)',
      'SELECT ''SKIP：wms_stocktake_order.profit_amount 已是 decimal(14,2)'' AS skip_note',
      'ALTER TABLE `wms_stocktake_order` MODIFY COLUMN `profit_amount` decimal(14, 2) NOT NULL DEFAULT 0.00 COMMENT ''盘盈金额合计'''))
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_stocktake_order' AND COLUMN_NAME = 'profit_amount');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2.13 wms_stocktake_order.loss_amount
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'SELECT ''SKIP：wms_stocktake_order.loss_amount 不存在，先执行 2026-11-21-wms-stocktake.sql'' AS skip_note',
    IF(MAX(COLUMN_TYPE) = 'decimal(14,2)',
      'SELECT ''SKIP：wms_stocktake_order.loss_amount 已是 decimal(14,2)'' AS skip_note',
      'ALTER TABLE `wms_stocktake_order` MODIFY COLUMN `loss_amount` decimal(14, 2) NOT NULL DEFAULT 0.00 COMMENT ''盘亏金额合计（取绝对值）'''))
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_stocktake_order' AND COLUMN_NAME = 'loss_amount');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2.14 wms_stocktake_order.diff_amount
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'SELECT ''SKIP：wms_stocktake_order.diff_amount 不存在，先执行 2026-11-21-wms-stocktake.sql'' AS skip_note',
    IF(MAX(COLUMN_TYPE) = 'decimal(14,2)',
      'SELECT ''SKIP：wms_stocktake_order.diff_amount 已是 decimal(14,2)'' AS skip_note',
      'ALTER TABLE `wms_stocktake_order` MODIFY COLUMN `diff_amount` decimal(14, 2) NOT NULL DEFAULT 0.00 COMMENT ''差异金额净额 = 盘盈 - 盘亏'''))
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_stocktake_order' AND COLUMN_NAME = 'diff_amount');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2.15 wms_transfer_item.amount
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'SELECT ''SKIP：wms_transfer_item.amount 不存在，先执行 2026-11-23-wms-transfer.sql'' AS skip_note',
    IF(MAX(COLUMN_TYPE) = 'decimal(14,2)',
      'SELECT ''SKIP：wms_transfer_item.amount 已是 decimal(14,2)'' AS skip_note',
      'ALTER TABLE `wms_transfer_item` MODIFY COLUMN `amount` decimal(14, 2) NOT NULL DEFAULT 0.00 COMMENT ''金额 = 调拨数量 × 单价'''))
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_transfer_item' AND COLUMN_NAME = 'amount');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2.16 wms_transfer_order.total_amount
SET @ddl = (
  SELECT IF(COUNT(*) = 0,
    'SELECT ''SKIP：wms_transfer_order.total_amount 不存在，先执行 2026-11-23-wms-transfer.sql'' AS skip_note',
    IF(MAX(COLUMN_TYPE) = 'decimal(14,2)',
      'SELECT ''SKIP：wms_transfer_order.total_amount 已是 decimal(14,2)'' AS skip_note',
      'ALTER TABLE `wms_transfer_order` MODIFY COLUMN `total_amount` decimal(14, 2) NOT NULL DEFAULT 0.00 COMMENT ''调拨金额合计'''))
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wms_transfer_order' AND COLUMN_NAME = 'total_amount');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ------------------------------------------------------------
-- 3) 口径门禁：应返回 0 行
--    单价类列名以 price / cost 结尾（含 cost_unit），金额类以 amount 结尾或名为 subtotal；
--    数量类 decimal(10, 2) 与评分、比率类列（confidence / win_rate / daily_stddev 等）不在口径内
-- ------------------------------------------------------------
SELECT TABLE_NAME, COLUMN_NAME, COLUMN_TYPE AS still_off_spec
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = DATABASE() AND DATA_TYPE = 'decimal'
  AND ((COLUMN_NAME REGEXP '(price$|cost$|cost_unit$)' AND COLUMN_TYPE <> 'decimal(12,4)')
    OR (COLUMN_NAME REGEXP '(amount$|subtotal$)' AND COLUMN_TYPE <> 'decimal(14,2)'))
ORDER BY TABLE_NAME, COLUMN_NAME;

-- ------------------------------------------------------------
-- 4) 存量不自洽证据：只读，不改数据
--    单价列历史上被 2 位存储截断过，所以「加宽后按存储单价重算」不等于已落库金额。
--    行数 > 0 只说明老单据要按 4 位单价重算才能对上，不代表本次加宽出错；
--    是否回填留给 P0-3 之后的数据对齐决策，本脚本不做 UPDATE。
-- ------------------------------------------------------------
SELECT 'quote_item 单价×数量 ≠ 报价小计' AS check_item, COUNT(*) AS inconsistent_rows
  FROM quote_item
 WHERE deleted = 0 AND unit_price IS NOT NULL
   AND ROUND(unit_price * IFNULL(quantity, 0), 2) <> IFNULL(subtotal, 0)
UNION ALL
SELECT 'purchase_order_item 单价×数量 ≠ 小计', COUNT(*)
  FROM purchase_order_item
 WHERE deleted = 0 AND unit_price IS NOT NULL
   AND ROUND(unit_price * IFNULL(quantity, 0), 2) <> IFNULL(subtotal, 0)
UNION ALL
SELECT 'wms_inbound_item 单价×合格量 ≠ 入库金额', COUNT(*)
  FROM wms_inbound_item
 WHERE deleted = 0 AND unit_price IS NOT NULL
   AND ROUND(unit_price * IFNULL(qualified_qty, 0), 2) <> IFNULL(amount, 0)
UNION ALL
SELECT 'wms_outbound_item 单价×出库量 ≠ 出库金额', COUNT(*)
  FROM wms_outbound_item
 WHERE deleted = 0 AND unit_price IS NOT NULL
   AND ROUND(unit_price * IFNULL(outbound_qty, 0), 2) <> IFNULL(amount, 0)
UNION ALL
SELECT 'wms_stocktake_item 单价×差异量 ≠ 差异金额', COUNT(*)
  FROM wms_stocktake_item
 WHERE deleted = 0 AND unit_price IS NOT NULL
   AND ROUND(unit_price * IFNULL(diff_qty, 0), 2) <> IFNULL(diff_amount, 0)
UNION ALL
SELECT 'wms_transfer_item 单价×调拨量 ≠ 金额', COUNT(*)
  FROM wms_transfer_item
 WHERE deleted = 0 AND unit_price IS NOT NULL
   AND ROUND(unit_price * IFNULL(transfer_qty, 0), 2) <> IFNULL(amount, 0)
UNION ALL
SELECT 'wms_inventory_log 变动量×成本单价 ≠ 成本金额', COUNT(*)
  FROM wms_inventory_log
 WHERE deleted = 0 AND unit_cost <> 0
   AND ROUND(change_qty * unit_cost, 2) <> IFNULL(cost_amount, 0)
UNION ALL
SELECT 'sale_order_item 数量×成交单价 ≠ 折前金额', COUNT(*)
  FROM sale_order_item
 WHERE deleted = 0 AND sale_price IS NOT NULL
   AND ROUND(qty * sale_price, 2) <> IFNULL(gross_amount, 0)
UNION ALL
SELECT 'sale_order_item 数量×成本单价 ≠ 成本金额', COUNT(*)
  FROM sale_order_item
 WHERE deleted = 0 AND cost_unit <> 0
   AND ROUND(qty * cost_unit, 2) <> IFNULL(cost_amount, 0)
UNION ALL
SELECT 'sale_return_item 数量×退款单价 ≠ 退款金额', COUNT(*)
  FROM sale_return_item
 WHERE deleted = 0 AND refund_price IS NOT NULL
   AND ROUND(qty * refund_price, 2) <> IFNULL(refund_amount, 0)
UNION ALL
SELECT 'sale_return_item 数量×成本单价 ≠ 冲减成本', COUNT(*)
  FROM sale_return_item
 WHERE deleted = 0 AND cost_unit <> 0
   AND ROUND(qty * cost_unit, 2) <> IFNULL(cost_amount, 0)
UNION ALL
SELECT 'wms_inventory 数量 ≠ 流水累计（台账不变式）', COUNT(*)
  FROM wms_inventory inv
 WHERE inv.deleted = 0
   AND inv.quantity <> (SELECT IFNULL(SUM(l.change_qty), 0)
                          FROM wms_inventory_log l
                         WHERE l.deleted = 0
                           AND l.warehouse_id = inv.warehouse_id
                           AND l.product_id = inv.product_id);

-- ------------------------------------------------------------
-- 5) 收口确认：应列出 32 列（本脚本 30 列 + 销售侧已是 12,4 的两个单价）
-- ------------------------------------------------------------
SELECT TABLE_NAME, COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE, COLUMN_DEFAULT, ORDINAL_POSITION
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = DATABASE() AND DATA_TYPE = 'decimal'
  AND ((COLUMN_NAME REGEXP '(price$|cost$|cost_unit$)' AND COLUMN_TYPE = 'decimal(12,4)')
    OR (COLUMN_NAME REGEXP '(amount$|subtotal$)' AND COLUMN_TYPE = 'decimal(14,2)'))
ORDER BY COLUMN_TYPE, TABLE_NAME, COLUMN_NAME;
