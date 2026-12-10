package com.supplychain.module.wms.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.DecimalScale;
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
import java.time.LocalDateTime;

/**
 * 库存变动唯一入口：锁行、校验、改数量、写流水
 * 业务代码不得绕过本类直接更新 wms_inventory，否则流水与库存数量会失去一致性
 *
 * @author supply-chain
 * @since 2026-11-18
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InventoryMovementSupport {

    /** 成本单价精度，与 wms_inventory.unit_cost decimal(12,4) 一致 */
    private static final int COST_SCALE = 4;

    private final WmsInventoryMapper inventoryMapper;
    private final WmsInventoryLogMapper inventoryLogMapper;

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
     * @return 变动后数量、本次成本单价与成本金额（带符号）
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
                    .build();
        }

        // 无锁探测库存行：首笔入库先建行再锁读，避免对不存在的行加锁引发间隙锁死锁
        WmsInventory probe = inventoryMapper.selectOne(new LambdaQueryWrapper<WmsInventory>()
                .eq(WmsInventory::getWarehouseId, cmd.getWarehouseId())
                .eq(WmsInventory::getProductId, cmd.getProductId()));
        if (probe == null) {
            try {
                inventoryMapper.insert(buildBlankRow(cmd));
            } catch (DuplicateKeyException ignored) {
                // 并发首笔入库，另一路已建行
            }
        }
        WmsInventory inventory = inventoryMapper.selectForUpdate(cmd.getWarehouseId(), cmd.getProductId());
        if (inventory == null) {
            throw new BusinessException("INSUFFICIENT_STOCK",
                    String.format("商品[%s]尚无库存记录，不能出库", cmd.getProductName()));
        }

        BigDecimal beforeQty = inventory.getQuantity() == null ? BigDecimal.ZERO : inventory.getQuantity();
        BigDecimal lockedQty = inventory.getLockedQty() == null ? BigDecimal.ZERO : inventory.getLockedQty();
        BigDecimal beforeCost = nvlCost(inventory.getUnitCost());
        BigDecimal availableQty = beforeQty.subtract(lockedQty);
        BigDecimal afterQty = beforeQty.add(delta);
        if (afterQty.compareTo(lockedQty) < 0) {
            throw new BusinessException("INSUFFICIENT_STOCK",
                    String.format("商品[%s]可用库存不足，当前可用 %s，本次需扣减 %s",
                            cmd.getProductName(), availableQty.stripTrailingZeros().toPlainString(),
                            delta.abs().stripTrailingZeros().toPlainString()));
        }
        BigDecimal afterCost = movingAverage(beforeQty, beforeCost, delta, cmd.getUnitCost());
        if (inventoryMapper.updateQuantityAndCostIfEnough(cmd.getWarehouseId(), cmd.getProductId(),
                delta, afterCost) == 0) {
            throw new BusinessException("INSUFFICIENT_STOCK",
                    String.format("商品[%s]可用库存不足，请刷新后重试", cmd.getProductName()));
        }

        // 入库按入账后的新均价记成本，出库按出库前均价记成本
        BigDecimal moveCost = delta.signum() > 0 ? afterCost : beforeCost;
        BigDecimal costAmount = writeLog(cmd, beforeQty, delta, afterQty, moveCost);
        return InventoryMoveResult.builder()
                .afterQty(afterQty)
                .unitCost(moveCost)
                .costAmount(costAmount)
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
     * 占用只影响可用量，不改在库数量，因此不写流水；调用方须在本次事务内先对同一库存行完成入库变动
     *
     * @param warehouseId 库存行所在仓库
     * @param productId   商品ID
     * @param productName 商品名称，仅用于异常文案
     * @param qty         占用数量，必须为正数
     */
    @Transactional(rollbackFor = Exception.class)
    public void lockInTransit(Long warehouseId, Long productId, String productName, BigDecimal qty) {
        if (qty == null || qty.signum() <= 0) {
            throw new BusinessException("WMS_LOCK_PARAM_INVALID", "在途占用数量必须大于 0");
        }
        if (inventoryMapper.increaseLocked(warehouseId, productId, qty) == 0) {
            throw new BusinessException("INVENTORY_LOCK_FAILED",
                    String.format("商品[%s]缺少库存行，无法登记在途占用", productName));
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
        if (qty == null || qty.signum() <= 0) {
            throw new BusinessException("WMS_LOCK_PARAM_INVALID", "在途释放数量必须大于 0");
        }
        if (inventoryMapper.decreaseLocked(warehouseId, productId, qty) == 0) {
            throw new BusinessException("INVENTORY_UNLOCK_FAILED",
                    String.format("商品[%s]在途占用不足，请刷新后重试", productName));
        }
    }

    /**
     * 新建库存行时用变动来源的商品快照，后续商品资料变更不影响已有库存行
     */
    private WmsInventory buildBlankRow(WmsInventoryMoveDTO cmd) {
        WmsInventory inventory = new WmsInventory();
        inventory.setWarehouseId(cmd.getWarehouseId());
        inventory.setStoreId(cmd.getStoreId());
        inventory.setProductId(cmd.getProductId());
        inventory.setProductCode(nullToEmpty(cmd.getProductCode()));
        inventory.setProductName(nullToEmpty(cmd.getProductName()));
        inventory.setSpecification(nullToEmpty(cmd.getSpecification()));
        inventory.setUnit(nullToEmpty(cmd.getUnit()));
        inventory.setQuantity(BigDecimal.ZERO);
        inventory.setLockedQty(BigDecimal.ZERO);
        inventory.setUnitCost(BigDecimal.ZERO);
        inventory.setVersion(0);
        return inventory;
    }

    private BigDecimal writeLog(WmsInventoryMoveDTO cmd, BigDecimal beforeQty, BigDecimal delta,
                                BigDecimal afterQty, BigDecimal unitCost) {
        WmsInventoryLog entity = new WmsInventoryLog();
        entity.setWarehouseId(cmd.getWarehouseId());
        entity.setStoreId(cmd.getStoreId());
        entity.setProductId(cmd.getProductId());
        entity.setProductCode(nullToEmpty(cmd.getProductCode()));
        entity.setProductName(nullToEmpty(cmd.getProductName()));
        entity.setUnit(nullToEmpty(cmd.getUnit()));
        entity.setChangeType(cmd.getChangeType());
        entity.setChangeQty(delta);
        entity.setBeforeQty(beforeQty);
        entity.setAfterQty(afterQty);
        entity.setUnitCost(DecimalScale.price(unitCost));
        entity.setCostAmount(DecimalScale.subtotal(unitCost, delta));
        entity.setSourceType(nullToEmpty(cmd.getSourceType()));
        entity.setSourceId(cmd.getSourceId());
        entity.setSourceNo(nullToEmpty(cmd.getSourceNo()));
        entity.setOperatorId(cmd.getOperatorId());
        entity.setOperatorName(nullToEmpty(cmd.getOperatorName()));
        entity.setOperateTime(cmd.getOperateTime() != null ? cmd.getOperateTime() : LocalDateTime.now());
        entity.setRemark(nullToEmpty(cmd.getRemark()));
        inventoryLogMapper.insert(entity);
        return entity.getCostAmount();
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private BigDecimal nvlCost(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
