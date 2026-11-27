package com.supplychain.module.wms.support;

import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.wms.dto.WmsInventoryMoveDTO;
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
     * 按明细扣减库存并写流水
     * 商品按 ID 升序逐行锁定，避免多明细单据交叉审核时互相等待形成死锁
     *
     * @param order        已审核通过的出库单
     * @param items        出库明细
     * @param operatorId   审核人ID
     * @param operatorName 审核人名称
     */
    public void deduct(WmsOutboundOrder order, List<WmsOutboundItem> items, Long operatorId, String operatorName) {
        String changeType = changeTypeOf(order.getOutboundType());
        items.stream()
                .filter(item -> nvl(item.getOutboundQty()).signum() > 0)
                .sorted(Comparator.comparing(WmsOutboundItem::getProductId))
                .forEach(item -> inventoryMovementSupport.move(WmsInventoryMoveDTO.builder()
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
                        .operatorId(operatorId)
                        .operatorName(operatorName)
                        .operateTime(order.getOutboundTime())
                        .remark(StatusEnum.WmsChangeType.getLabel(changeType))
                        .build()));
    }

    /**
     * 已出库单据作废：按明细数量写「出库作废回滚」流水把库存加回。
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
        items.stream()
                .filter(item -> nvl(item.getOutboundQty()).signum() > 0)
                .sorted(Comparator.comparing(WmsOutboundItem::getProductId))
                .forEach(item -> inventoryMovementSupport.move(WmsInventoryMoveDTO.builder()
                        .warehouseId(order.getWarehouseId())
                        .storeId(order.getStoreId())
                        .productId(item.getProductId())
                        .productCode(item.getProductCode())
                        .productName(item.getProductName())
                        .specification(item.getSpecification())
                        .unit(item.getUnit())
                        .changeType(changeType)
                        .changeQty(item.getOutboundQty())
                        .sourceType(LOG_SOURCE_TYPE_OUTBOUND)
                        .sourceId(order.getId())
                        .sourceNo(order.getOutboundNo())
                        .operatorId(operatorId)
                        .operatorName(operatorName)
                        .operateTime(now)
                        .remark(StatusEnum.WmsChangeType.getLabel(changeType))
                        .build()));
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
