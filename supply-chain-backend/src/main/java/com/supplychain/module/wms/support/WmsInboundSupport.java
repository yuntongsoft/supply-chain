package com.supplychain.module.wms.support;

import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.finance.support.LedgerSupport;
import com.supplychain.module.wms.dto.WmsInventoryMoveDTO;
import com.supplychain.module.wms.entity.WmsInboundItem;
import com.supplychain.module.wms.entity.WmsInboundOrder;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;

/**
 * 入库规则收口：入库单作废时按合格入库数量反向冲销库存
 *
 * @author supply-chain
 * @since 2026-11-27
 */
@Component
@RequiredArgsConstructor
public class WmsInboundSupport {

    /** 流水来源：本模块入库单，source_id/source_no 都指向入库单 */
    public static final String LOG_SOURCE_TYPE_INBOUND = "wms_inbound_order";

    private final InventoryMovementSupport inventoryMovementSupport;
    private final LedgerSupport ledgerSupport;

    /**
     * 反向冲销：按明细的合格入库数量写「入库作废回滚」流水，并冲回收货时登的应付分录。
     * 商品按 ID 升序逐行锁定，库存不足（已被出库或占用于在途）时整笔回滚
     *
     * @param order        已入库的入库单
     * @param items        入库明细
     * @param operatorId   作废人ID
     * @param operatorName 作废人名称
     * @param now          作废时刻
     */
    public void reverse(WmsInboundOrder order, List<WmsInboundItem> items,
                        Long operatorId, String operatorName, LocalDateTime now) {
        String changeType = StatusEnum.WmsChangeType.INBOUND_CANCEL_OUT.getValue();
        items.stream()
                .filter(item -> nvl(item.getQualifiedQty()).signum() > 0)
                .sorted(Comparator.comparing(WmsInboundItem::getProductId))
                .forEach(item -> {
                    inventoryMovementSupport.move(WmsInventoryMoveDTO.builder()
                            .warehouseId(order.getWarehouseId())
                            .storeId(order.getStoreId())
                            .productId(item.getProductId())
                            .productCode(item.getProductCode())
                            .productName(item.getProductName())
                            .specification(item.getSpecification())
                            .unit(item.getUnit())
                            .changeType(changeType)
                            .changeQty(item.getQualifiedQty().negate())
                            // 冲销只回到这张入库单带来的批次，不能按先到期先出扣别批
                            .batchNo(item.getBatchNo())
                            .forceBatch(true)
                            .sourceType(LOG_SOURCE_TYPE_INBOUND)
                            .sourceId(order.getId())
                            .sourceNo(order.getInboundNo())
                            .operatorId(operatorId)
                            .operatorName(operatorName)
                            .operateTime(now)
                            .remark(StatusEnum.WmsChangeType.getLabel(changeType))
                            .build());
                    // 收货生成的入库单才有 receiving_item_id，其他入库类型（盘盈、手工）本就不进应付台账
                    if (item.getReceivingItemId() != null) {
                        ledgerSupport.reverseByKey(StatusEnum.LedgerEntryType.PURCHASE_RECEIVING.getValue(),
                                LedgerSupport.SRC_RECEIVING_ITEM, item.getReceivingItemId(),
                                operatorId, operatorName, "入库单作废，冲回收货应付");
                    }
                });
    }

    private BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
