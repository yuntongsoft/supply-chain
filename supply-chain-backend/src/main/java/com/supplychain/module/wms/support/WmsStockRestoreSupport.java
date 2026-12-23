package com.supplychain.module.wms.support;

import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.DecimalScale;
import com.supplychain.module.wms.dto.WmsInventoryMoveDTO;
import com.supplychain.module.wms.dto.WmsStockRestoreDTO;
import com.supplychain.module.wms.entity.WmsInventoryLog;
import com.supplychain.module.wms.entity.WmsStockRestoreAction;
import com.supplychain.module.wms.mapper.WmsInventoryLogMapper;
import com.supplychain.module.wms.mapper.WmsStockRestoreActionMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

/**
 * 退货与作废回到原出库批次：按原流水的剩余额度逐批补回，action_key 去重、restored_qty 控额度。
 * 存量流水额度未核实（restored_qty 为空）时不猜批次，剩余数量按调用方给的成本快照补进未分批库存行，
 * 以免库存总量因缺一条可追溯流水而少记；撤销恢复时按补货流水回到同一批次出库，
 * 批次在期间已被卖掉的部分按可用量兜底
 *
 * @author LiuShengDong
 * @since 2026-12-13
 */
@Component
@RequiredArgsConstructor
public class WmsStockRestoreSupport {

    private final WmsInventoryLogMapper inventoryLogMapper;
    private final WmsStockRestoreActionMapper restoreActionMapper;
    private final InventoryMovementSupport inventoryMovementSupport;

    /**
     * 恢复原出库批次
     *
     * @param cmd 恢复参数
     * @return 本次实际补回的总数量（含无原流水可回时按旧口径补登的部分）
     */
    @Transactional(rollbackFor = Exception.class)
    public BigDecimal restore(WmsStockRestoreDTO cmd) {
        BigDecimal requested = DecimalScale.quantity(cmd.getRequestedQty());
        if (requested == null || requested.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        int inserted = restoreActionMapper.insertIgnore(cmd.getActionKey(), cmd.getRestoreSourceType(),
                cmd.getRestoreSourceId(), cmd.getRestoreSourceNo(), cmd.getRestoreSourceItemId(),
                requested, null);
        if (inserted == 0) {
            // 同一动作已执行过：返回首次登记的数量，不能再补一次
            WmsStockRestoreAction existing = restoreActionMapper.selectByActionKey(cmd.getActionKey());
            return existing == null || existing.getRequestedQty() == null
                    ? BigDecimal.ZERO : existing.getRequestedQty();
        }
        WmsStockRestoreAction action = restoreActionMapper.selectByActionKey(cmd.getActionKey());
        if (action == null) {
            throw new BusinessException("STOCK_RESTORE_CONFLICT", "恢复动作登记失败，请重试");
        }

        BigDecimal restored = restoreOriginalBatches(cmd, action, requested);
        restoreActionMapper.complete(cmd.getActionKey(), restored);
        if (restored.compareTo(requested) < 0) {
            fallbackMove(cmd, requested.subtract(restored));
        }
        return requested;
    }

    /**
     * 撤销一次恢复动作：把当初补回的原批次按同一批次重新出库，并归还原流水额度。
     * 该批次在退货与作废之间已被卖掉时，批次部分扣到可用量为 0，剩余量按先到期先出兜底；
     * 没有补货凭证的存量单据按请求量整笔兜底出库
     *
     * @param cmd 与当初恢复同一 actionKey 的出库参数
     */
    @Transactional(rollbackFor = Exception.class)
    public void reverseRestore(WmsStockRestoreDTO cmd) {
        BigDecimal requested = nvl(DecimalScale.quantity(cmd.getRequestedQty()));
        if (requested.signum() <= 0) {
            return;
        }
        WmsStockRestoreAction action = restoreActionMapper.selectByActionKey(cmd.getActionKey());
        if (action == null || action.getRestoredQty() == null || action.getRestoredQty().signum() <= 0) {
            moveFefo(cmd, null, requested);
            return;
        }
        BigDecimal reissued = BigDecimal.ZERO;
        for (WmsInventoryLog restoreLog : inventoryLogMapper.selectRestoreLogsForUpdate(action.getId(),
                action.getSourceType(), action.getSourceId(), action.getSourceItemId())) {
            BigDecimal qty = nvl(restoreLog.getChangeQty()).abs();
            if (qty.signum() <= 0) {
                continue;
            }
            if (inventoryLogMapper.decreaseRestoredQty(restoreLog.getOriginalLogId(), qty) == 0) {
                throw new BusinessException("STOCK_RESTORE_CONFLICT",
                        String.format("商品[%s]的恢复额度已变化，请刷新后重试", restoreLog.getProductName()));
            }
            BigDecimal available = inventoryMovementSupport.availableQty(
                    cmd.getWarehouseId(), restoreLog.getProductId(), restoreLog.getBatchNo());
            BigDecimal exact = DecimalScale.quantity(nvl(available).min(qty));
            if (exact.signum() > 0) {
                move(cmd, restoreLog, exact, restoreLog.getBatchNo() == null ? "" : restoreLog.getBatchNo());
            }
            BigDecimal remain = qty.subtract(exact);
            if (remain.signum() > 0) {
                moveFefo(cmd, restoreLog, remain);
            }
            reissued = reissued.add(qty);
        }
        BigDecimal unrestored = requested.subtract(reissued);
        if (unrestored.signum() > 0) {
            // 当初无原流水可回、按未分批补登的部分没有补货凭证，只能按先到期先出出库
            moveFefo(cmd, null, unrestored);
        }
    }

    private void moveFefo(WmsStockRestoreDTO cmd, WmsInventoryLog origin, BigDecimal qty) {
        move(cmd, origin, qty, null);
    }

    /**
     * 出库方向与恢复相反：批次为空时走先到期先出，指定批次时只扣该批次
     */
    private void move(WmsStockRestoreDTO cmd, WmsInventoryLog origin, BigDecimal qty, String batchNo) {
        WmsInventoryMoveDTO.WmsInventoryMoveDTOBuilder builder = WmsInventoryMoveDTO.builder()
                .warehouseId(cmd.getWarehouseId())
                .storeId(cmd.getStoreId())
                .productId(origin != null ? origin.getProductId() : cmd.getProductId())
                .productCode(origin != null ? origin.getProductCode() : cmd.getProductCode())
                .productName(origin != null ? origin.getProductName() : cmd.getProductName())
                .specification(cmd.getSpecification())
                .unit(origin != null ? origin.getUnit() : cmd.getUnit())
                .changeType(cmd.getChangeType())
                .changeQty(qty.negate())
                .sourceType(cmd.getRestoreSourceType())
                .sourceId(cmd.getRestoreSourceId())
                .sourceNo(cmd.getRestoreSourceNo())
                .operatorId(cmd.getOperatorId())
                .operatorName(cmd.getOperatorName())
                .operateTime(cmd.getOperateTime())
                .remark(StatusEnum.WmsChangeType.getLabel(cmd.getChangeType()));
        if (batchNo != null) {
            builder.batchNo(batchNo).forceBatch(true);
        }
        inventoryMovementSupport.move(builder.build());
    }

    /**
     * 按原流水顺序逐批补回：按原批次号、生产日期与供应商入库，成本取当初出库时的批次均价
     */
    private BigDecimal restoreOriginalBatches(WmsStockRestoreDTO cmd, WmsStockRestoreAction action,
                                              BigDecimal requested) {
        String batchKey = cmd.getOriginBatchNo() == null ? null : cmd.getOriginBatchNo().trim();
        List<WmsInventoryLog> origins = inventoryLogMapper.selectRestorableLogsForUpdate(
                cmd.getOriginSourceType(), cmd.getOriginSourceId(), cmd.getOriginSourceItemId(),
                cmd.getProductId(), batchKey);
        BigDecimal remaining = requested;
        BigDecimal restored = BigDecimal.ZERO;
        for (WmsInventoryLog origin : origins) {
            if (remaining.signum() <= 0) {
                break;
            }
            BigDecimal quota = nvl(origin.getChangeQty()).abs().subtract(nvl(origin.getRestoredQty()));
            BigDecimal take = DecimalScale.quantity(remaining.min(quota));
            if (take.signum() <= 0) {
                continue;
            }
            if (inventoryLogMapper.increaseRestoredQty(origin.getId(), take) == 0) {
                throw new BusinessException("STOCK_RESTORE_CONFLICT",
                        String.format("商品[%s]的原出库额度已被其他操作占用，请刷新后重试", origin.getProductName()));
            }
            inventoryMovementSupport.move(WmsInventoryMoveDTO.builder()
                    .warehouseId(cmd.getWarehouseId())
                    .storeId(cmd.getStoreId())
                    .productId(origin.getProductId())
                    .productCode(origin.getProductCode())
                    .productName(origin.getProductName())
                    .unit(origin.getUnit())
                    .changeType(cmd.getChangeType())
                    .changeQty(take)
                    .unitCost(origin.getUnitCost())
                    .batchNo(origin.getBatchNo())
                    .productionDate(origin.getProductionDate())
                    .expiryDate(origin.getExpiryDate())
                    .supplierId(origin.getSupplierId())
                    .sourceType(cmd.getRestoreSourceType())
                    .sourceId(cmd.getRestoreSourceId())
                    .sourceNo(cmd.getRestoreSourceNo())
                    .sourceItemId(cmd.getRestoreSourceItemId())
                    .originalLogId(origin.getId())
                    .restoreActionId(action.getId())
                    .operatorId(cmd.getOperatorId())
                    .operatorName(cmd.getOperatorName())
                    .operateTime(cmd.getOperateTime())
                    .remark(StatusEnum.WmsChangeType.getLabel(cmd.getChangeType()))
                    .build());
            restored = restored.add(take);
            remaining = remaining.subtract(take);
        }
        return restored;
    }

    /**
     * 无原流水可回时按旧口径补登：不指定批次，成本取调用方快照，只保证库存总量不漏
     */
    private void fallbackMove(WmsStockRestoreDTO cmd, BigDecimal qty) {
        inventoryMovementSupport.move(WmsInventoryMoveDTO.builder()
                .warehouseId(cmd.getWarehouseId())
                .storeId(cmd.getStoreId())
                .productId(cmd.getProductId())
                .productCode(cmd.getProductCode())
                .productName(cmd.getProductName())
                .specification(cmd.getSpecification())
                .unit(cmd.getUnit())
                .changeType(cmd.getChangeType())
                .changeQty(qty)
                .unitCost(cmd.getUnitCost())
                .sourceType(cmd.getRestoreSourceType())
                .sourceId(cmd.getRestoreSourceId())
                .sourceNo(cmd.getRestoreSourceNo())
                .operatorId(cmd.getOperatorId())
                .operatorName(cmd.getOperatorName())
                .operateTime(cmd.getOperateTime())
                .remark(StatusEnum.WmsChangeType.getLabel(cmd.getChangeType()))
                .build());
    }

    private BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
