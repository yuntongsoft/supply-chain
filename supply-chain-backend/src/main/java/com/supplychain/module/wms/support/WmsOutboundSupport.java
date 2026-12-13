package com.supplychain.module.wms.support;

import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.DecimalScale;
import com.supplychain.module.finance.dto.LedgerMoveDTO;
import com.supplychain.module.finance.support.LedgerSupport;
import com.supplychain.module.wms.dto.InventoryMoveLine;
import com.supplychain.module.wms.dto.InventoryMoveResult;
import com.supplychain.module.wms.dto.WmsInventoryMoveDTO;
import com.supplychain.module.wms.dto.WmsStockRestoreDTO;
import com.supplychain.module.wms.entity.WmsOutboundItem;
import com.supplychain.module.wms.entity.WmsOutboundOrder;
import com.supplychain.module.wms.mapper.WmsInboundItemMapper;
import com.supplychain.module.wms.mapper.WmsOutboundItemMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * 出库规则收口：类型到流水类型的映射、退供额度校验、按明细扣减与作废回冲库存
 * 库存数量只能通过 InventoryMovementSupport 变更，本类只负责把出库单翻译成变动指令
 *
 * @author supply-chain
 * @since 2026-11-19
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WmsOutboundSupport {

    /** 流水来源：本模块出库单，source_id/source_no 都指向出库单 */
    private static final String LOG_SOURCE_TYPE_OUTBOUND = "wms_outbound_order";

    /** 本期可发起的出库类型；0-门店配送、2-调拨出库属调拨期，不开放入口 */
    private static final Set<String> INITIABLE_TYPES = Set.of(
            StatusEnum.WmsOutboundType.PURCHASE_RETURN.getValue(),
            StatusEnum.WmsOutboundType.OTHER.getValue(),
            StatusEnum.WmsOutboundType.LOSS.getValue(),
            StatusEnum.WmsOutboundType.REQUISITION.getValue());

    private final WmsOutboundItemMapper outboundItemMapper;
    private final WmsInboundItemMapper inboundItemMapper;
    private final InventoryMovementSupport inventoryMovementSupport;
    private final WmsStockRestoreSupport stockRestoreSupport;
    private final LedgerSupport ledgerSupport;

    /**
     * 校验出库类型在本期可发起
     */
    public void requireInitiable(String outboundType) {
        if (outboundType == null || !INITIABLE_TYPES.contains(outboundType)) {
            throw new BusinessException("OUTBOUND_TYPE_INVALID", "该出库类型暂不支持发起，请选择采购退货、报损、领用或其他出库");
        }
    }

    /**
     * 出库类型对应的库存流水变动类型
     *
     * @param outboundType 字典 wms_outbound_type
     * @return 字典 wms_change_type
     */
    public String changeTypeOf(String outboundType) {
        StatusEnum.WmsOutboundType type = parseType(outboundType);
        if (type == null) {
            throw new BusinessException("OUTBOUND_TYPE_INVALID", "未知的出库类型: " + outboundType);
        }
        return switch (type) {
            case STORE_DELIVERY, TRANSFER -> StatusEnum.WmsChangeType.TRANSFER_OUT.getValue();
            case PURCHASE_RETURN -> StatusEnum.WmsChangeType.RETURN_SUPPLIER_OUT.getValue();
            case LOSS -> StatusEnum.WmsChangeType.LOSS_OUT.getValue();
            case REQUISITION -> StatusEnum.WmsChangeType.REQUISITION_OUT.getValue();
            case OTHER -> StatusEnum.WmsChangeType.OTHER_OUT.getValue();
        };
    }

    /**
     * 退供额度校验：同一采购单明细上「已出库 + 在途待审核」的退供数量不得超过其合格入库数量
     * 库存是否足够由扣减环节兜底，这里拦的是账面超退
     *
     * @param excludeOrderId 需要排除的出库单 ID，审核时传本单，登记时传 0
     * @param items          本次出库明细
     */
    public void requireWithinReturnQuota(Long excludeOrderId, List<WmsOutboundItem> items) {
        if (items == null || items.isEmpty()) {
            return;
        }
        for (WmsOutboundItem item : items) {
            if (item.getOrderItemId() == null) {
                throw new BusinessException("ORDER_ITEM_MISSING", "采购退货必须关联采购单明细");
            }
            BigDecimal inboundQty = nvl(inboundItemMapper.sumQualifiedQtyByOrderItem(item.getOrderItemId()));
            if (inboundQty.signum() <= 0) {
                throw new BusinessException("RETURN_QUOTA_EXCEEDED",
                        String.format("商品[%s]在该采购单下尚无入库记录，不能退货", item.getProductName()));
            }
            BigDecimal occupiedQty = nvl(outboundItemMapper.sumOccupiedQtyByOrderItem(
                    item.getOrderItemId(), excludeOrderId == null ? 0L : excludeOrderId));
            if (occupiedQty.add(nvl(item.getOutboundQty())).compareTo(inboundQty) > 0) {
                throw new BusinessException("RETURN_QUOTA_EXCEEDED",
                        String.format("商品[%s]退供数量超过已入库数量，已入库 %s，已退及在途 %s，本次 %s",
                                item.getProductName(), plain(inboundQty), plain(occupiedQty), plain(item.getOutboundQty())));
            }
        }
    }

    /**
     * 按明细扣减库存并写流水；采购退货同时按行冲减应付，其他出库类型不涉及往来
     * 跨批次扣减时按实际消耗批次把明细拆成多行，退供金额仍按拆分前整行登记
     * 商品按 ID 升序逐行锁定，避免多明细单据交叉审核时互相等待形成死锁
     *
     * @param order        已审核通过的出库单
     * @param items        出库明细
     * @param operatorId   审核人ID
     * @param operatorName 审核人名称
     */
    public void deduct(WmsOutboundOrder order, List<WmsOutboundItem> items, Long operatorId, String operatorName) {
        String changeType = changeTypeOf(order.getOutboundType());
        boolean purchaseReturn = StatusEnum.WmsOutboundType.PURCHASE_RETURN.getValue().equals(order.getOutboundType());
        // 归期顺序与迁移 5.3 的 COALESCE(outbound_time, audit_time, create_time) 一致，
        // 审核链路已在内存里补好出库时间，这里只兜住直接调本方法的旧数据
        LocalDateTime outboundTime = order.getOutboundTime() != null ? order.getOutboundTime()
                : (order.getAuditTime() != null ? order.getAuditTime()
                : (order.getCreateTime() != null ? order.getCreateTime() : LocalDateTime.now()));
        items.stream()
                .filter(item -> nvl(item.getOutboundQty()).signum() > 0)
                .sorted(Comparator.comparing(WmsOutboundItem::getProductId))
                .forEach(item -> {
                    // 退供金额按拆分前的整行算，拆批次后单行金额只代表一个批次，不再是该明细的退供总额
                    BigDecimal returnTotal = purchaseReturn ? returnAmount(item) : null;
                    // 逐批次结果用于拆行；sourceItemId 把流水挂回明细，后续退货与作废据此按批次回补
                    InventoryMoveResult result = inventoryMovementSupport.moveWithCost(WmsInventoryMoveDTO.builder()
                            .warehouseId(order.getWarehouseId())
                            .storeId(order.getStoreId())
                            .productId(item.getProductId())
                            .productCode(item.getProductCode())
                            .productName(item.getProductName())
                            .specification(item.getSpecification())
                            .unit(item.getUnit())
                            .changeType(changeType)
                            .changeQty(nvl(item.getOutboundQty()).negate())
                            .sourceType(LOG_SOURCE_TYPE_OUTBOUND)
                            .sourceId(order.getId())
                            .sourceNo(order.getOutboundNo())
                            .sourceItemId(item.getId())
                            .operatorId(operatorId)
                            .operatorName(operatorName)
                            .operateTime(outboundTime)
                            .remark(StatusEnum.WmsChangeType.getLabel(changeType))
                            .build());
                    if (purchaseReturn && order.getSupplierId() != null) {
                        BigDecimal amount = DecimalScale.amount(returnTotal);
                        if (amount == null || amount.signum() == 0) {
                            // 四级取价全空的退供行没有金额可入：库存照常扣，只把这一行记进日志，
                            // 与迁移 5.3 的「算出来为 0 不落行」同口径，不能让一整单审核被一行崩掉
                            log.warn("[退供应付] 商品[{}]出库金额与单价均缺失，本次不入往来台账, outboundItemId: {}",
                                    item.getProductName(), item.getId());
                        } else {
                            ledgerSupport.record(LedgerMoveDTO.builder()
                                    .entryType(StatusEnum.LedgerEntryType.PURCHASE_RETURN.getValue())
                                    .partyId(order.getSupplierId())
                                    .partyName(order.getSupplierName())
                                    .amount(amount.negate())
                                    .bizDate(outboundTime.toLocalDate())
                                    .orderId(order.getOrderId())
                                    .orderItemId(item.getOrderItemId())
                                    .productId(item.getProductId())
                                    .sourceType(LedgerSupport.SRC_OUTBOUND_ITEM)
                                    .sourceId(item.getId())
                                    .sourceNo(order.getOutboundNo())
                                    .eventTime(outboundTime)
                                    .operatorId(operatorId)
                                    .operatorName(operatorName)
                                    .remark("采购退货出库，冲减应付")
                                    .build());
                        }
                    }
                    splitByBatch(item, result.getLines());
                });
    }

    /**
     * 把明细按实际消耗批次拆行：首行沿用原明细，其余批次追加新行。
     * 金额随数量分摊且末行承接舍分差额，拆完各行合计仍等于原行金额
     */
    private void splitByBatch(WmsOutboundItem item, List<InventoryMoveLine> lines) {
        if (lines == null || lines.isEmpty()) {
            return;
        }
        BigDecimal totalAmount = nvl(item.getAmount());
        BigDecimal allocated = BigDecimal.ZERO;
        for (int i = 0; i < lines.size(); i++) {
            InventoryMoveLine line = lines.get(i);
            BigDecimal qty = nvl(line.getChangeQty()).abs();
            BigDecimal amount = i == lines.size() - 1
                    ? totalAmount.subtract(allocated)
                    : nvl(DecimalScale.subtotal(item.getUnitPrice(), qty));
            allocated = allocated.add(amount);
            if (i == 0) {
                fillBatchLine(item, line, qty, amount);
                outboundItemMapper.updateById(item);
            } else {
                WmsOutboundItem child = new WmsOutboundItem();
                child.setOutboundId(item.getOutboundId());
                child.setOrderItemId(item.getOrderItemId());
                child.setProductId(item.getProductId());
                child.setProductCode(item.getProductCode());
                child.setProductName(item.getProductName());
                child.setSpecification(item.getSpecification());
                child.setUnit(item.getUnit());
                child.setUnitPrice(item.getUnitPrice());
                child.setRemark(item.getRemark());
                fillBatchLine(child, line, qty, amount);
                outboundItemMapper.insert(child);
            }
        }
    }

    private void fillBatchLine(WmsOutboundItem target, InventoryMoveLine line, BigDecimal qty, BigDecimal amount) {
        target.setBatchNo(line.getBatchNo() == null ? "" : line.getBatchNo());
        target.setExpiryDate(line.getExpiryDate());
        target.setOutboundQty(qty);
        target.setAmount(amount);
    }

    /**
     * 已出库单据作废：按明细当初消耗的批次逐条把库存加回，退供单同步冲回应付方向。
     * 商品按 ID 升序逐行锁定，与扣减保持同一加锁顺序
     *
     * @param order        已出库的出库单
     * @param items        出库明细
     * @param operatorId   作废人ID
     * @param operatorName 作废人名称
     * @param now          作废时刻
     */
    public void reverse(WmsOutboundOrder order, List<WmsOutboundItem> items,
                        Long operatorId, String operatorName, LocalDateTime now) {
        String changeType = StatusEnum.WmsChangeType.OUTBOUND_CANCEL_IN.getValue();
        boolean purchaseReturn = StatusEnum.WmsOutboundType.PURCHASE_RETURN.getValue().equals(order.getOutboundType());
        items.stream()
                .filter(item -> nvl(item.getOutboundQty()).signum() > 0)
                .sorted(Comparator.comparing(WmsOutboundItem::getProductId))
                .forEach(item -> {
                    stockRestoreSupport.restore(WmsStockRestoreDTO.builder()
                            .warehouseId(order.getWarehouseId())
                            .storeId(order.getStoreId())
                            .productId(item.getProductId())
                            .productCode(item.getProductCode())
                            .productName(item.getProductName())
                            .specification(item.getSpecification())
                            .unit(item.getUnit())
                            .changeType(changeType)
                            // 同单同商品的逐批次流水共用原始明细ID，拆出的子行按商品+批次定位；
                            // 批次为空说明是拆行前的存量单据，不按批次过滤，交给原流水逐条归位
                            .originSourceType(LOG_SOURCE_TYPE_OUTBOUND)
                            .originSourceId(order.getId())
                            .originBatchNo(item.getBatchNo())
                            .restoreSourceType(LOG_SOURCE_TYPE_OUTBOUND)
                            .restoreSourceId(order.getId())
                            .restoreSourceNo(order.getOutboundNo())
                            .restoreSourceItemId(item.getId())
                            .actionKey(LOG_SOURCE_TYPE_OUTBOUND + ":" + order.getId() + ":" + item.getId() + ":cancel")
                            .requestedQty(item.getOutboundQty())
                            .operatorId(operatorId)
                            .operatorName(operatorName)
                            .operateTime(now)
                            .build());
                    if (purchaseReturn) {
                        // 退供分录按拆行前的原明细登记，拆出的子行反查不到分录，这里是无害的空操作
                        ledgerSupport.reverseByKey(StatusEnum.LedgerEntryType.PURCHASE_RETURN.getValue(),
                                LedgerSupport.SRC_OUTBOUND_ITEM, item.getId(),
                                operatorId, operatorName, "采购退货出库单作废，恢复应付");
                    }
                });
    }

    /**
     * 退供金额：明细小计未落或为 0 时按出库数量 × 单价回算，与迁移脚本 5.3 的兜底一致
     */
    private BigDecimal returnAmount(WmsOutboundItem item) {
        BigDecimal amount = item.getAmount();
        if (amount != null && amount.signum() != 0) {
            return amount;
        }
        return DecimalScale.subtotal(item.getUnitPrice(), item.getOutboundQty());
    }

    private StatusEnum.WmsOutboundType parseType(String outboundType) {
        for (StatusEnum.WmsOutboundType type : StatusEnum.WmsOutboundType.values()) {
            if (type.getValue().equals(outboundType)) {
                return type;
            }
        }
        return null;
    }

    private BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private String plain(BigDecimal value) {
        return nvl(value).stripTrailingZeros().toPlainString();
    }
}
