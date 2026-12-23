package com.supplychain.module.wms.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.DecimalScale;
import com.supplychain.module.wms.dto.InventoryMoveLine;
import com.supplychain.module.wms.dto.InventoryMoveResult;
import com.supplychain.module.wms.dto.WmsInventoryMoveDTO;
import com.supplychain.module.wms.entity.WmsInventory;
import com.supplychain.module.wms.entity.WmsInventoryLog;
import com.supplychain.module.wms.mapper.WmsInventoryLogMapper;
import com.supplychain.module.wms.mapper.WmsInventoryMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 库存变动唯一入口：锁行、校验、改数量、写流水
 * 库存行按「仓库 + 商品 + 批次」拆分，出库按有效期先到期先出跨批次扣减，
 * 业务代码不得绕过本类直接更新 wms_inventory，否则流水与库存数量会失去一致性
 *
 * @author LiuShengDong
 * @since 2026-11-18
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InventoryMovementSupport {

    /** 成本单价精度，与 wms_inventory.unit_cost decimal(12,4) 一致 */
    private static final int COST_SCALE = 4;

    /** 先到期先出：有效期升序、空值排后，同效期按主键升序 */
    private static final Comparator<WmsInventory> FEFO = Comparator
            .comparing(WmsInventory::getExpiryDate, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(WmsInventory::getId);

    private final WmsInventoryMapper inventoryMapper;
    private final WmsInventoryLogMapper inventoryLogMapper;

    /**
     * 指定批次当前的可用量；批次为空表示未分批库存行。
     * 供退货作废按原批次回冲前判断该批次还剩多少，实际扣减仍由 move 的条件更新兜底并发
     *
     * @param warehouseId 仓库ID
     * @param productId   商品ID
     * @param batchNo     批次号，为空匹配未分批行
     * @return 该批次可用量合计，无可用行时返回 0
     */
    public BigDecimal availableQty(Long warehouseId, Long productId, String batchNo) {
        return inventoryMapper.selectAllForUpdate(warehouseId, productId).stream()
                .filter(row -> sameBatch(row.getBatchNo(), batchNo))
                .map(this::availableOf)
                .filter(qty -> qty.signum() > 0)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * 只读预排先到期先出的扣减批次：调拨在「先入后出」的加锁顺序下需要提前知道要搬哪些批次，
     * 实际扣减仍逐批严格校验，预排后批次被卖空会让整笔调拨回滚重试
     *
     * @param warehouseId 调出仓库
     * @param productId   商品ID
     * @param productName 商品名称，仅用于异常文案
     * @param qty         需要扣减的数量
     * @return 逐批次扣减计划，changeQty 为负；数量非正时返回空列表
     */
    public List<InventoryMoveLine> planFefo(Long warehouseId, Long productId, String productName, BigDecimal qty) {
        BigDecimal remaining = DecimalScale.quantity(nvl(qty));
        if (remaining.signum() <= 0) {
            return Collections.emptyList();
        }
        List<WmsInventory> candidates = inventoryMapper.selectList(new LambdaQueryWrapper<WmsInventory>()
                        .eq(WmsInventory::getWarehouseId, warehouseId)
                        .eq(WmsInventory::getProductId, productId))
                .stream()
                .filter(row -> availableOf(row).signum() > 0)
                .sorted(FEFO)
                .collect(Collectors.toList());
        BigDecimal availableSum = candidates.stream().map(this::availableOf)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (availableSum.compareTo(remaining) < 0) {
            throw new BusinessException("INSUFFICIENT_STOCK",
                    String.format("商品[%s]可用库存不足，当前可用 %s，本次需扣减 %s",
                            productName, plain(availableSum), plain(remaining)));
        }
        List<InventoryMoveLine> lines = new ArrayList<>();
        for (WmsInventory row : candidates) {
            if (remaining.signum() == 0) {
                break;
            }
            BigDecimal take = DecimalScale.quantity(availableOf(row).min(remaining));
            if (take.signum() <= 0) {
                continue;
            }
            BigDecimal unitCost = nvlCost(row.getUnitCost());
            lines.add(InventoryMoveLine.builder()
                    .batchNo(normalizeBatchNo(row.getBatchNo()))
                    .productionDate(row.getProductionDate())
                    .expiryDate(row.getExpiryDate())
                    .supplierId(row.getSupplierId())
                    .changeQty(take.negate())
                    .beforeQty(nvl(row.getQuantity()))
                    .afterQty(nvl(row.getQuantity()).subtract(take))
                    .unitCost(unitCost)
                    .costAmount(DecimalScale.subtotal(unitCost, take.negate()))
                    .build());
            remaining = remaining.subtract(take);
        }
        return lines;
    }

    /**
     * 执行一次库存变动
     *
     * @param cmd 变动参数，changeQty 带符号
     * @return 变动后的库存数量
     */
    @Transactional(rollbackFor = Exception.class)
    public BigDecimal move(WmsInventoryMoveDTO cmd) {
        return moveWithCost(cmd).getAfterQty();
    }

    /**
     * 执行一次库存变动并返回本次成本快照
     * 销售出库要在同一事务里把成本落到销售明细，不能等事务提交后再回查流水
     *
     * @param cmd 变动参数，changeQty 带符号
     * @return 变动后数量、本次成本单价与成本金额（带符号），以及逐批次明细
     */
    @Transactional(rollbackFor = Exception.class)
    public InventoryMoveResult moveWithCost(WmsInventoryMoveDTO cmd) {
        if (cmd.getWarehouseId() == null || cmd.getProductId() == null) {
            throw new BusinessException("WMS_MOVE_PARAM_INVALID", "库存变动缺少仓库或商品");
        }
        // 台账数量口径 2 位：先归一再算余额，流水与库存行才是同一批数字
        BigDecimal delta = cmd.getChangeQty() == null ? BigDecimal.ZERO
                : DecimalScale.quantity(cmd.getChangeQty());
        if (delta.signum() == 0) {
            return InventoryMoveResult.builder()
                    .afterQty(BigDecimal.ZERO)
                    .unitCost(BigDecimal.ZERO)
                    .costAmount(BigDecimal.ZERO)
                    .lines(Collections.emptyList())
                    .build();
        }

        String batchNo = normalizeBatchNo(cmd.getBatchNo());
        if (delta.signum() > 0) {
            ensureInboundRow(cmd, batchNo);
        }
        List<WmsInventory> rows = inventoryMapper.selectAllForUpdate(cmd.getWarehouseId(), cmd.getProductId());
        if (rows.isEmpty()) {
            throw new BusinessException("INSUFFICIENT_STOCK",
                    String.format("商品[%s]尚无库存记录，不能出库", cmd.getProductName()));
        }
        return delta.signum() > 0
                ? moveIn(cmd, rows, batchNo, delta)
                : moveOut(cmd, rows, batchNo, delta);
    }

    /**
     * 入库落账到指定批次：批次行不存在时先建行，再按批次移动加权平均重算成本
     */
    private InventoryMoveResult moveIn(WmsInventoryMoveDTO cmd, List<WmsInventory> rows,
                                       String batchNo, BigDecimal delta) {
        WmsInventory row = rows.stream()
                .filter(item -> sameBatch(item.getBatchNo(), batchNo))
                .findFirst()
                .orElseThrow(() -> new BusinessException("INVENTORY_ROW_MISSING",
                        String.format("商品[%s]的批次[%s]库存行不存在，请重试", cmd.getProductName(), batchNo)));

        BigDecimal beforeQty = nvl(row.getQuantity());
        BigDecimal beforeCost = nvl(row.getUnitCost());
        BigDecimal afterCost = movingAverage(beforeQty, beforeCost, delta, cmd.getUnitCost());
        if (inventoryMapper.addQuantityById(row.getId(), delta, afterCost) == 0) {
            throw new BusinessException("INVENTORY_ROW_MISSING",
                    String.format("商品[%s]库存行已变更，请刷新后重试", cmd.getProductName()));
        }

        LocalDate productionDate = cmd.getProductionDate() != null ? cmd.getProductionDate() : row.getProductionDate();
        LocalDate expiryDate = cmd.getExpiryDate() != null ? cmd.getExpiryDate() : row.getExpiryDate();
        Long supplierId = cmd.getSupplierId() != null ? cmd.getSupplierId() : row.getSupplierId();
        if (!sameMeta(row, productionDate, expiryDate, supplierId)) {
            inventoryMapper.updateBatchMetaById(row.getId(), productionDate, expiryDate, supplierId);
        }

        BigDecimal afterQty = beforeQty.add(delta);
        BigDecimal costAmount = writeLog(cmd, batchNo, productionDate, expiryDate, supplierId,
                beforeQty, delta, afterQty, afterCost);
        InventoryMoveLine line = InventoryMoveLine.builder()
                .batchNo(batchNo)
                .productionDate(productionDate)
                .expiryDate(expiryDate)
                .changeQty(delta)
                .beforeQty(beforeQty)
                .afterQty(afterQty)
                .unitCost(afterCost)
                .costAmount(costAmount)
                .build();
        return InventoryMoveResult.builder()
                .afterQty(afterQty)
                .unitCost(afterCost)
                .costAmount(costAmount)
                .lines(List.of(line))
                .build();
    }

    /**
     * 出库扣减：严格批次只扣该行，否则按先到期先出跨批次扣减并逐批次写流水
     */
    private InventoryMoveResult moveOut(WmsInventoryMoveDTO cmd, List<WmsInventory> rows,
                                        String batchNo, BigDecimal delta) {
        boolean exactBatch = Boolean.TRUE.equals(cmd.getForceBatch());
        List<WmsInventory> candidates = new ArrayList<>();
        for (WmsInventory row : rows) {
            if (exactBatch && !sameBatch(row.getBatchNo(), batchNo)) {
                continue;
            }
            if (availableOf(row).signum() > 0) {
                candidates.add(row);
            }
        }
        candidates.sort(FEFO);
        BigDecimal totalBefore = rows.stream().map(row -> nvl(row.getQuantity()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal remaining = delta.abs();
        BigDecimal totalCost = BigDecimal.ZERO;
        BigDecimal availableSum = candidates.stream().map(this::availableOf)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        // 先按候选行合计校验，不足时整笔拒绝，避免扣掉一部分批次再抛异常
        if (availableSum.compareTo(remaining) < 0) {
            throw new BusinessException("INSUFFICIENT_STOCK",
                    String.format("商品[%s]可用库存不足，当前可用 %s，本次需扣减 %s",
                            cmd.getProductName(), plain(availableSum), plain(remaining)));
        }
        List<InventoryMoveLine> lines = new ArrayList<>();
        for (WmsInventory row : candidates) {
            if (remaining.signum() == 0) {
                break;
            }
            BigDecimal take = DecimalScale.quantity(availableOf(row).min(remaining));
            if (take.signum() <= 0) {
                continue;
            }
            BigDecimal beforeQty = nvl(row.getQuantity());
            BigDecimal unitCost = nvlCost(row.getUnitCost());
            BigDecimal changeQty = take.negate();
            if (inventoryMapper.deductAvailableById(row.getId(), changeQty) == 0) {
                throw new BusinessException("INSUFFICIENT_STOCK",
                        String.format("商品[%s]可用库存不足，请刷新后重试", cmd.getProductName()));
            }
            BigDecimal costAmount = writeLog(cmd, normalizeBatchNo(row.getBatchNo()),
                    row.getProductionDate(), row.getExpiryDate(), row.getSupplierId(),
                    beforeQty, changeQty, beforeQty.subtract(take), unitCost);
            totalCost = totalCost.add(costAmount);
            lines.add(InventoryMoveLine.builder()
                    .batchNo(normalizeBatchNo(row.getBatchNo()))
                    .productionDate(row.getProductionDate())
                    .expiryDate(row.getExpiryDate())
                    .supplierId(row.getSupplierId())
                    .changeQty(changeQty)
                    .beforeQty(beforeQty)
                    .afterQty(beforeQty.subtract(take))
                    .unitCost(unitCost)
                    .costAmount(costAmount)
                    .build());
            remaining = remaining.subtract(take);
        }
        BigDecimal afterQty = totalBefore.add(delta);
        BigDecimal unitCost = delta.abs().signum() == 0 ? BigDecimal.ZERO
                : totalCost.abs().divide(delta.abs(), COST_SCALE, RoundingMode.HALF_UP);
        return InventoryMoveResult.builder()
                .afterQty(afterQty)
                .unitCost(unitCost)
                .costAmount(totalCost)
                .lines(lines)
                .build();
    }

    /**
     * 移动加权平均：入库用「原在库金额 + 本次入库金额」除新数量，出库与无价入库保持原均价
     */
    private BigDecimal movingAverage(BigDecimal beforeQty, BigDecimal beforeCost, BigDecimal delta,
                                     BigDecimal inboundUnitCost) {
        BigDecimal price = DecimalScale.price(inboundUnitCost);
        if (delta.signum() <= 0 || price == null || price.signum() <= 0) {
            return beforeCost.setScale(COST_SCALE, RoundingMode.HALF_UP);
        }
        BigDecimal afterQty = beforeQty.add(delta);
        BigDecimal amount = beforeQty.max(BigDecimal.ZERO).multiply(beforeCost)
                .add(delta.multiply(price));
        return amount.divide(afterQty, COST_SCALE, RoundingMode.HALF_UP);
    }

    /**
     * 在途占用：调拨审核时把调入数量标记为不可用，收货确认后释放。
     * 占用只影响可用量，不改在库数量，因此不写流水；调用方须在本次事务内先对同一库存行完成入库变动。
     * 未指定批次时按先到期先出占用，指定批次时只占用该批次
     *
     * @param warehouseId 库存行所在仓库
     * @param productId   商品ID
     * @param productName 商品名称，仅用于异常文案
     * @param qty         占用数量，必须为正数
     */
    @Transactional(rollbackFor = Exception.class)
    public void lockInTransit(Long warehouseId, Long productId, String productName, BigDecimal qty) {
        lockInTransit(warehouseId, productId, productName, qty, null);
    }

    /**
     * 指定批次的在途占用，批次为空表示不限定批次
     */
    @Transactional(rollbackFor = Exception.class)
    public void lockInTransit(Long warehouseId, Long productId, String productName, BigDecimal qty,
                              String batchNo) {
        if (qty == null || qty.signum() <= 0) {
            throw new BusinessException("WMS_LOCK_PARAM_INVALID", "在途占用数量必须大于 0");
        }
        List<WmsInventory> rows = inventoryMapper.selectAllForUpdate(warehouseId, productId);
        if (rows.isEmpty()) {
            throw new BusinessException("INVENTORY_LOCK_FAILED",
                    String.format("商品[%s]缺少库存行，无法登记在途占用", productName));
        }
        String targetBatch = normalizeBatchNo(batchNo);
        boolean exactBatch = batchNo != null;
        List<WmsInventory> candidates = new ArrayList<>();
        for (WmsInventory row : rows) {
            if ((!exactBatch || sameBatch(row.getBatchNo(), targetBatch)) && availableOf(row).signum() > 0) {
                candidates.add(row);
            }
        }
        candidates.sort(FEFO);

        BigDecimal remaining = DecimalScale.quantity(qty);
        for (WmsInventory row : candidates) {
            if (remaining.signum() == 0) {
                break;
            }
            BigDecimal take = DecimalScale.quantity(availableOf(row).min(remaining));
            if (take.signum() <= 0) {
                continue;
            }
            if (inventoryMapper.increaseLockedById(row.getId(), take) == 0) {
                throw new BusinessException("INVENTORY_LOCK_FAILED",
                        String.format("商品[%s]可用库存不足，无法登记在途占用", productName));
            }
            remaining = remaining.subtract(take);
        }
        if (remaining.signum() > 0) {
            throw new BusinessException("INVENTORY_LOCK_FAILED",
                    String.format("商品[%s]可用库存不足，无法登记在途占用", productName));
        }
    }

    /**
     * 释放在途占用：收货确认与调拨作废回滚调用，占用不足时说明已被其他单据释放
     *
     * @param warehouseId 库存行所在仓库
     * @param productId   商品ID
     * @param productName 商品名称，仅用于异常文案
     * @param qty         释放数量，必须为正数
     */
    @Transactional(rollbackFor = Exception.class)
    public void unlockInTransit(Long warehouseId, Long productId, String productName, BigDecimal qty) {
        unlockInTransit(warehouseId, productId, productName, qty, null);
    }

    /**
     * 指定批次的在途释放，批次为空表示不限定批次
     */
    @Transactional(rollbackFor = Exception.class)
    public void unlockInTransit(Long warehouseId, Long productId, String productName, BigDecimal qty,
                                String batchNo) {
        if (qty == null || qty.signum() <= 0) {
            throw new BusinessException("WMS_LOCK_PARAM_INVALID", "在途释放数量必须大于 0");
        }
        List<WmsInventory> rows = inventoryMapper.selectAllForUpdate(warehouseId, productId);
        String targetBatch = normalizeBatchNo(batchNo);
        boolean exactBatch = batchNo != null;
        List<WmsInventory> candidates = new ArrayList<>();
        for (WmsInventory row : rows) {
            if ((!exactBatch || sameBatch(row.getBatchNo(), targetBatch)) && nvl(row.getLockedQty()).signum() > 0) {
                candidates.add(row);
            }
        }
        candidates.sort(FEFO);

        BigDecimal remaining = DecimalScale.quantity(qty);
        for (WmsInventory row : candidates) {
            if (remaining.signum() == 0) {
                break;
            }
            BigDecimal take = DecimalScale.quantity(nvl(row.getLockedQty()).min(remaining));
            if (take.signum() <= 0) {
                continue;
            }
            if (inventoryMapper.decreaseLockedById(row.getId(), take) == 0) {
                throw new BusinessException("INVENTORY_UNLOCK_FAILED",
                        String.format("商品[%s]在途占用不足，请刷新后重试", productName));
            }
            remaining = remaining.subtract(take);
        }
        if (remaining.signum() > 0) {
            throw new BusinessException("INVENTORY_UNLOCK_FAILED",
                    String.format("商品[%s]在途占用不足，请刷新后重试", productName));
        }
    }

    /**
     * 入库前先确认批次行存在：无锁探测后再插入，避免对不存在的行加锁引发间隙锁死锁
     */
    private void ensureInboundRow(WmsInventoryMoveDTO cmd, String batchNo) {
        if (probeRow(cmd.getWarehouseId(), cmd.getProductId(), batchNo) != null) {
            return;
        }
        try {
            inventoryMapper.insert(buildBlankRow(cmd, batchNo));
        } catch (DuplicateKeyException ignored) {
            // 并发首笔入库，另一路已建行
        }
    }

    private WmsInventory probeRow(Long warehouseId, Long productId, String batchNo) {
        LambdaQueryWrapper<WmsInventory> wrapper = new LambdaQueryWrapper<WmsInventory>()
                .eq(WmsInventory::getWarehouseId, warehouseId)
                .eq(WmsInventory::getProductId, productId);
        if (batchNo == null || batchNo.isEmpty()) {
            wrapper.and(q -> q.isNull(WmsInventory::getBatchNo).or().eq(WmsInventory::getBatchNo, ""));
        } else {
            wrapper.eq(WmsInventory::getBatchNo, batchNo);
        }
        return inventoryMapper.selectOne(wrapper);
    }

    /**
     * 新建库存行时用变动来源的商品快照，后续商品资料变更不影响已有库存行
     */
    private WmsInventory buildBlankRow(WmsInventoryMoveDTO cmd, String batchNo) {
        WmsInventory inventory = new WmsInventory();
        inventory.setWarehouseId(cmd.getWarehouseId());
        inventory.setStoreId(cmd.getStoreId());
        inventory.setProductId(cmd.getProductId());
        inventory.setBatchNo(batchNo);
        inventory.setProductCode(nullToEmpty(cmd.getProductCode()));
        inventory.setProductName(nullToEmpty(cmd.getProductName()));
        inventory.setSpecification(nullToEmpty(cmd.getSpecification()));
        inventory.setUnit(nullToEmpty(cmd.getUnit()));
        inventory.setQuantity(BigDecimal.ZERO);
        inventory.setLockedQty(BigDecimal.ZERO);
        inventory.setAvailableQty(BigDecimal.ZERO);
        inventory.setUnitCost(BigDecimal.ZERO);
        inventory.setProductionDate(cmd.getProductionDate());
        inventory.setExpiryDate(cmd.getExpiryDate());
        inventory.setSupplierId(cmd.getSupplierId());
        inventory.setVersion(0);
        return inventory;
    }

    private BigDecimal writeLog(WmsInventoryMoveDTO cmd, String batchNo, LocalDate productionDate,
                                LocalDate expiryDate, Long supplierId, BigDecimal beforeQty,
                                BigDecimal delta, BigDecimal afterQty, BigDecimal unitCost) {
        WmsInventoryLog entity = new WmsInventoryLog();
        entity.setWarehouseId(cmd.getWarehouseId());
        entity.setStoreId(cmd.getStoreId());
        entity.setProductId(cmd.getProductId());
        entity.setProductCode(nullToEmpty(cmd.getProductCode()));
        entity.setProductName(nullToEmpty(cmd.getProductName()));
        entity.setUnit(nullToEmpty(cmd.getUnit()));
        entity.setBatchNo(nullToEmpty(batchNo));
        entity.setProductionDate(productionDate);
        entity.setExpiryDate(expiryDate);
        entity.setSupplierId(supplierId);
        entity.setChangeType(cmd.getChangeType());
        entity.setChangeQty(delta);
        entity.setBeforeQty(beforeQty);
        entity.setAfterQty(afterQty);
        entity.setUnitCost(DecimalScale.price(unitCost));
        entity.setCostAmount(DecimalScale.subtotal(unitCost, delta));
        entity.setSourceType(nullToEmpty(cmd.getSourceType()));
        entity.setSourceId(cmd.getSourceId());
        entity.setSourceNo(nullToEmpty(cmd.getSourceNo()));
        entity.setSourceItemId(cmd.getSourceItemId());
        // 真实出库流水登记恢复额度；退回与作废产生的补货流水不带额度
        if (cmd.getSourceItemId() != null && cmd.getOriginalLogId() == null) {
            entity.setRestoredQty(BigDecimal.ZERO);
        }
        entity.setOriginalLogId(cmd.getOriginalLogId());
        entity.setRestoreActionId(cmd.getRestoreActionId());
        entity.setOperatorId(cmd.getOperatorId());
        entity.setOperatorName(nullToEmpty(cmd.getOperatorName()));
        entity.setOperateTime(cmd.getOperateTime() != null ? cmd.getOperateTime() : LocalDateTime.now());
        entity.setRemark(nullToEmpty(cmd.getRemark()));
        inventoryLogMapper.insert(entity);
        return entity.getCostAmount();
    }

    private boolean sameMeta(WmsInventory row, LocalDate productionDate, LocalDate expiryDate, Long supplierId) {
        return Objects.equals(row.getProductionDate(), productionDate)
                && Objects.equals(row.getExpiryDate(), expiryDate)
                && Objects.equals(row.getSupplierId(), supplierId);
    }

    private boolean sameBatch(String rowBatchNo, String batchNo) {
        return normalizeBatchNo(rowBatchNo).equals(normalizeBatchNo(batchNo));
    }

    private String normalizeBatchNo(String batchNo) {
        if (batchNo == null) {
            return "";
        }
        String trimmed = batchNo.trim();
        return trimmed.isEmpty() ? "" : trimmed;
    }

    private BigDecimal availableOf(WmsInventory inventory) {
        if (inventory.getAvailableQty() != null) {
            return inventory.getAvailableQty();
        }
        return nvl(inventory.getQuantity()).subtract(nvl(inventory.getLockedQty()));
    }

    private String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private BigDecimal nvlCost(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
