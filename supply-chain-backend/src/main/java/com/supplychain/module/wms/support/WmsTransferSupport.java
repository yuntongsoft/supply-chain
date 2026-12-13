package com.supplychain.module.wms.support;

import cn.hutool.core.util.IdUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.DecimalScale;
import com.supplychain.module.wms.dto.InventoryMoveLine;
import com.supplychain.module.wms.dto.InventoryMoveResult;
import com.supplychain.module.wms.dto.WmsInventoryMoveDTO;
import com.supplychain.module.wms.entity.WmsInboundItem;
import com.supplychain.module.wms.entity.WmsInboundOrder;
import com.supplychain.module.wms.entity.WmsInventory;
import com.supplychain.module.wms.entity.WmsOutboundItem;
import com.supplychain.module.wms.entity.WmsOutboundOrder;
import com.supplychain.module.wms.entity.WmsTransferItem;
import com.supplychain.module.wms.entity.WmsTransferOrder;
import com.supplychain.module.wms.mapper.WmsInboundItemMapper;
import com.supplychain.module.wms.mapper.WmsInboundOrderMapper;
import com.supplychain.module.wms.mapper.WmsInventoryMapper;
import com.supplychain.module.wms.mapper.WmsOutboundItemMapper;
import com.supplychain.module.wms.mapper.WmsOutboundOrderMapper;
import com.supplychain.module.wms.mapper.WmsTransferItemMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 调拨规则收口：调出扣减、调入在途入账、收货解锁与成对凭证生成
 * 审核时按先到期先出消耗调出仓批次，跨批次把一条明细拆成多行，调入仓落到同一批次，
 * 在途占用也按批次登记与释放，批次与成本随货走；
 * 库存数量只能通过 InventoryMovementSupport 变更，本类负责把调拨单翻译成两侧变动指令
 *
 * @author supply-chain
 * @since 2026-11-23
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WmsTransferSupport {

    /** 流水来源：本模块调拨单，source_id/source_no 都指向调拨单 */
    public static final String LOG_SOURCE_TYPE_TRANSFER = WmsSourceType.TRANSFER;

    /** 调拨单号前缀 */
    private static final String TRANSFER_NO_PREFIX = "TR";

    /** 成对凭证沿用与手工出库一致的前缀 */
    private static final String OUTBOUND_NO_PREFIX = "OB";
    private static final String INBOUND_NO_PREFIX = "IN";

    /** 本期可发起的调拨类型：0-门店配送与 2-调拨出库流程同构，均按门店间调拨处理 */
    private static final Set<String> INITIABLE_TYPES = Set.of(
            StatusEnum.WmsTransferType.STORE_DELIVERY.getValue(),
            StatusEnum.WmsTransferType.TRANSFER.getValue());

    private final WmsInventoryMapper inventoryMapper;
    private final WmsOutboundOrderMapper outboundOrderMapper;
    private final WmsOutboundItemMapper outboundItemMapper;
    private final WmsInboundOrderMapper inboundOrderMapper;
    private final WmsInboundItemMapper inboundItemMapper;
    private final WmsTransferItemMapper transferItemMapper;
    private final InventoryMovementSupport inventoryMovementSupport;

    /**
     * 校验调拨类型在本期可发起
     */
    public void requireInitiable(String transferType) {
        if (transferType == null || !INITIABLE_TYPES.contains(transferType)) {
            throw new BusinessException("TRANSFER_TYPE_INVALID", "请选择调拨类型：门店配送或调拨出库");
        }
    }

    /**
     * 调拨单号
     */
    public String nextTransferNo() {
        return TRANSFER_NO_PREFIX + IdUtil.getSnowflakeNextIdStr();
    }

    /**
     * 调出仓库的可用量（在库减去在途占用），按批次汇总；登记时用于提示，审核时由扣减环节强校验
     */
    public BigDecimal availableQty(Long warehouseId, Long productId) {
        return inventoryMapper.selectList(new LambdaQueryWrapper<WmsInventory>()
                        .eq(WmsInventory::getWarehouseId, warehouseId)
                        .eq(WmsInventory::getProductId, productId))
                .stream()
                .map(inventory -> inventory.getAvailableQty() != null ? inventory.getAvailableQty()
                        : nvl(inventory.getQuantity()).subtract(nvl(inventory.getLockedQty())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * 审核通过入账：调出扣减、调入增加在途占用，并成对生成出库单与待收货入库单。
     * 商品按 ID 升序、同一商品按仓库 ID 升序加锁，避免交叉调拨互相等待形成死锁；
     * 调出按先到期先出消耗批次，跨批次拆成多条明细后逐批搬运，调入仓落到同批次
     *
     * @param order        待审核调拨单，凭证号与关联 ID 在本方法内回填
     * @param items        调拨明细
     * @param operatorId   审核人ID
     * @param operatorName 审核人名称
     * @param now          审核时刻，库存生效时间与凭证时间一致
     */
    public void applyTransfer(WmsTransferOrder order, List<WmsTransferItem> items,
                              Long operatorId, String operatorName, LocalDateTime now) {
        List<WmsTransferItem> sorted = items.stream()
                .filter(item -> nvl(item.getTransferQty()).signum() > 0)
                .sorted(Comparator.comparing(WmsTransferItem::getProductId))
                .collect(Collectors.toList());
        if (sorted.isEmpty()) {
            throw new BusinessException("TRANSFER_ITEM_MISSING", "调拨单没有明细，不能审核通过");
        }

        boolean fromFirst = order.getFromWarehouseId().compareTo(order.getToWarehouseId()) <= 0;
        List<WmsTransferItem> expanded = new ArrayList<>();
        for (WmsTransferItem item : sorted) {
            List<InventoryMoveLine> lines;
            List<WmsTransferItem> rows;
            if (fromFirst) {
                lines = deductFromSource(order, item, operatorId, operatorName, now);
                rows = splitByBatch(order, item, lines);
                for (int i = 0; i < rows.size(); i++) {
                    moveIn(order, rows.get(i), unitCostOf(lines.get(i)), operatorId, operatorName, now);
                }
            } else {
                // 先入后出时调出仓尚未加锁，先按只读 FEFO 预排批次，扣减时逐批严格校验
                lines = inventoryMovementSupport.planFefo(order.getFromWarehouseId(), item.getProductId(),
                        item.getProductName(), item.getTransferQty());
                rows = splitByBatch(order, item, lines);
                for (int i = 0; i < rows.size(); i++) {
                    moveIn(order, rows.get(i), unitCostOf(lines.get(i)), operatorId, operatorName, now);
                }
                for (WmsTransferItem row : rows) {
                    moveOut(order, row, operatorId, operatorName, now);
                }
            }
            expanded.addAll(rows);
        }
        // 跨批次拆行后明细行数增加，项数按拆行后的行数回写，与详情列表一致
        order.setTotalItems(expanded.size());
        createVouchers(order, expanded, operatorId, operatorName, now);
    }

    /**
     * 调出扣减：先到期先出跨批次消耗，返回逐批次结果用于拆行
     */
    private List<InventoryMoveLine> deductFromSource(WmsTransferOrder order, WmsTransferItem item,
                                                     Long operatorId, String operatorName, LocalDateTime now) {
        String changeType = StatusEnum.WmsChangeType.TRANSFER_OUT.getValue();
        InventoryMoveResult result = inventoryMovementSupport.moveWithCost(moveCmd(order,
                order.getFromWarehouseId(), order.getFromStoreId(), item, nvl(item.getTransferQty()).negate(),
                operatorId, operatorName, now)
                .changeType(changeType)
                .remark(StatusEnum.WmsChangeType.getLabel(changeType))
                .build());
        return result.getLines();
    }

    /**
     * 把明细按实际消耗批次拆行：首行沿用原明细，其余批次追加新行。
     * 金额按拆分前单价分摊且末行承接舍分差额，拆完各行合计仍等于原行金额
     */
    private List<WmsTransferItem> splitByBatch(WmsTransferOrder order, WmsTransferItem item,
                                               List<InventoryMoveLine> lines) {
        BigDecimal totalAmount = nvl(item.getAmount());
        BigDecimal allocated = BigDecimal.ZERO;
        List<WmsTransferItem> rows = new ArrayList<>(lines.size());
        for (int i = 0; i < lines.size(); i++) {
            InventoryMoveLine line = lines.get(i);
            BigDecimal qty = nvl(line.getChangeQty()).abs();
            BigDecimal amount = i == lines.size() - 1
                    ? totalAmount.subtract(allocated)
                    : nvl(DecimalScale.subtotal(item.getUnitPrice(), qty));
            allocated = allocated.add(amount);
            WmsTransferItem row = i == 0 ? item : copyOf(item);
            row.setBatchNo(line.getBatchNo() == null ? "" : line.getBatchNo());
            row.setProductionDate(line.getProductionDate());
            row.setExpiryDate(line.getExpiryDate());
            row.setSupplierId(line.getSupplierId());
            row.setTransferQty(qty);
            row.setAmount(amount);
            if (i == 0) {
                transferItemMapper.updateById(row);
            } else {
                row.setId(null);
                row.setTransferId(order.getId());
                // 账面可用是登记时的整单快照，子行没有独立快照；book_qty 列非空，落库后是默认 0，页面按无快照显示
                row.setBookQty(null);
                transferItemMapper.insert(row);
            }
            rows.add(row);
        }
        return rows;
    }

    private WmsTransferItem copyOf(WmsTransferItem source) {
        WmsTransferItem copy = new WmsTransferItem();
        copy.setTransferId(source.getTransferId());
        copy.setProductId(source.getProductId());
        copy.setProductCode(source.getProductCode());
        copy.setProductName(source.getProductName());
        copy.setSpecification(source.getSpecification());
        copy.setUnit(source.getUnit());
        copy.setUnitPrice(source.getUnitPrice());
        copy.setRemark(source.getRemark());
        return copy;
    }

    /**
     * 调入单价取调出批次的实际均价；批次无成本时返回 null，由 moveIn 退回登记单价
     */
    private BigDecimal unitCostOf(InventoryMoveLine line) {
        BigDecimal cost = line.getUnitCost();
        return cost != null && cost.signum() > 0 ? cost : null;
    }

    /**
     * 收货确认：按审核时占用的批次释放在途占用，入库单转为已入库；库存数量不再变化
     *
     * @param order 待收货调拨单
     * @param items 调拨明细
     */
    public void releaseInTransit(WmsTransferOrder order, List<WmsTransferItem> items) {
        items.stream()
                .filter(item -> nvl(item.getTransferQty()).signum() > 0)
                .sorted(Comparator.comparing(WmsTransferItem::getProductId))
                .forEach(item -> inventoryMovementSupport.unlockInTransit(order.getToWarehouseId(),
                        item.getProductId(), item.getProductName(), item.getTransferQty(), item.getBatchNo()));
    }

    private void moveOut(WmsTransferOrder order, WmsTransferItem item, Long operatorId, String operatorName,
                         LocalDateTime now) {
        String changeType = StatusEnum.WmsChangeType.TRANSFER_OUT.getValue();
        inventoryMovementSupport.move(moveCmd(order, order.getFromWarehouseId(), order.getFromStoreId(), item,
                nvl(item.getTransferQty()).negate(), operatorId, operatorName, now)
                .changeType(changeType)
                .batchNo(item.getBatchNo())
                .forceBatch(true)
                .remark(StatusEnum.WmsChangeType.getLabel(changeType))
                .build());
    }

    /**
     * 调入落账与在途占用都锚定同一批次，避免在途占用按先到期先出锁到调入仓的既有库存
     */
    private void moveIn(WmsTransferOrder order, WmsTransferItem item, BigDecimal unitCost,
                        Long operatorId, String operatorName, LocalDateTime now) {
        String changeType = StatusEnum.WmsChangeType.TRANSFER_IN.getValue();
        inventoryMovementSupport.move(moveCmd(order, order.getToWarehouseId(), order.getToStoreId(), item,
                item.getTransferQty(), operatorId, operatorName, now)
                .changeType(changeType)
                .unitCost(unitCost != null ? unitCost : item.getUnitPrice())
                .batchNo(item.getBatchNo())
                .productionDate(item.getProductionDate())
                .expiryDate(item.getExpiryDate())
                .supplierId(item.getSupplierId())
                .remark("调拨入库（在途）")
                .build());
        inventoryMovementSupport.lockInTransit(order.getToWarehouseId(), item.getProductId(),
                item.getProductName(), item.getTransferQty(), item.getBatchNo());
    }

    private WmsInventoryMoveDTO.WmsInventoryMoveDTOBuilder moveCmd(WmsTransferOrder order, Long warehouseId,
                                                                   Long storeId, WmsTransferItem item,
                                                                   BigDecimal changeQty, Long operatorId,
                                                                   String operatorName, LocalDateTime now) {
        return WmsInventoryMoveDTO.builder()
                .warehouseId(warehouseId)
                .storeId(storeId)
                .productId(item.getProductId())
                .productCode(item.getProductCode())
                .productName(item.getProductName())
                .specification(item.getSpecification())
                .unit(item.getUnit())
                .changeQty(changeQty)
                .sourceType(LOG_SOURCE_TYPE_TRANSFER)
                .sourceId(order.getId())
                .sourceNo(order.getTransferNo())
                .operatorId(operatorId)
                .operatorName(operatorName)
                .operateTime(now);
    }

    /**
     * 成对凭证：出库单直接置为已出库（库存已在本事务扣减），入库单置为待收货（数量已入账、在途占用）
     */
    private void createVouchers(WmsTransferOrder order, List<WmsTransferItem> items,
                                Long operatorId, String operatorName, LocalDateTime now) {
        WmsOutboundOrder outbound = new WmsOutboundOrder();
        outbound.setOutboundNo(OUTBOUND_NO_PREFIX + IdUtil.getSnowflakeNextIdStr());
        outbound.setWarehouseId(order.getFromWarehouseId());
        outbound.setStoreId(order.getFromStoreId());
        outbound.setOutboundType(order.getTransferType());
        outbound.setSourceType(LOG_SOURCE_TYPE_TRANSFER);
        outbound.setSourceNo(order.getTransferNo());
        outbound.setTotalQty(order.getTotalQty());
        outbound.setTotalAmount(order.getTotalAmount());
        outbound.setOutboundTime(now);
        outbound.setStatus(StatusEnum.WmsOutboundStatus.OUTBOUND.getValue());
        outbound.setOperatorId(order.getOperatorId());
        outbound.setOperatorName(order.getOperatorName());
        outbound.setAuditId(operatorId);
        outbound.setAuditName(operatorName);
        outbound.setAuditTime(now);
        outbound.setAuditRemark("调拨审核自动生成");
        outbound.setRemark("门店调拨出库");
        outboundOrderMapper.insert(outbound);

        for (WmsTransferItem item : items) {
            WmsOutboundItem outboundItem = new WmsOutboundItem();
            outboundItem.setOutboundId(outbound.getId());
            outboundItem.setProductId(item.getProductId());
            outboundItem.setProductCode(item.getProductCode());
            outboundItem.setProductName(item.getProductName());
            outboundItem.setSpecification(item.getSpecification());
            outboundItem.setUnit(item.getUnit());
            outboundItem.setBatchNo(item.getBatchNo());
            outboundItem.setExpiryDate(item.getExpiryDate());
            outboundItem.setOutboundQty(item.getTransferQty());
            outboundItem.setUnitPrice(item.getUnitPrice());
            outboundItem.setAmount(item.getAmount());
            outboundItem.setRemark(item.getRemark());
            outboundItemMapper.insert(outboundItem);
        }

        WmsInboundOrder inbound = new WmsInboundOrder();
        inbound.setInboundNo(INBOUND_NO_PREFIX + IdUtil.getSnowflakeNextIdStr());
        inbound.setWarehouseId(order.getToWarehouseId());
        inbound.setStoreId(order.getToStoreId());
        inbound.setInboundType(StatusEnum.WmsInboundType.TRANSFER.getValue());
        inbound.setSourceType(LOG_SOURCE_TYPE_TRANSFER);
        inbound.setSourceId(order.getId());
        inbound.setSourceNo(order.getTransferNo());
        inbound.setTotalQty(order.getTotalQty());
        inbound.setTotalAmount(order.getTotalAmount());
        inbound.setStatus(StatusEnum.WmsInboundStatus.PENDING_RECEIPT.getValue());
        inbound.setOperatorId(operatorId);
        inbound.setOperatorName(operatorName);
        inbound.setRemark("门店调拨待收货");
        inboundOrderMapper.insert(inbound);

        for (WmsTransferItem item : items) {
            WmsInboundItem inboundItem = new WmsInboundItem();
            inboundItem.setInboundId(inbound.getId());
            inboundItem.setProductId(item.getProductId());
            inboundItem.setProductCode(item.getProductCode());
            inboundItem.setProductName(item.getProductName());
            inboundItem.setSpecification(item.getSpecification());
            inboundItem.setUnit(item.getUnit());
            inboundItem.setBatchNo(item.getBatchNo());
            inboundItem.setProductionDate(item.getProductionDate());
            inboundItem.setExpiryDate(item.getExpiryDate());
            inboundItem.setExpectedQty(item.getTransferQty());
            inboundItem.setReceivedQty(item.getTransferQty());
            inboundItem.setQualifiedQty(item.getTransferQty());
            inboundItem.setDamagedQty(BigDecimal.ZERO);
            inboundItem.setShortageQty(BigDecimal.ZERO);
            inboundItem.setUnitPrice(item.getUnitPrice());
            inboundItem.setAmount(item.getAmount());
            inboundItem.setRemark(item.getRemark());
            inboundItemMapper.insert(inboundItem);
        }

        order.setOutboundId(outbound.getId());
        order.setOutboundNo(outbound.getOutboundNo());
        order.setInboundId(inbound.getId());
        order.setInboundNo(inbound.getInboundNo());
    }

    private BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
