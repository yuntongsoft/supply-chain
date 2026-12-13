package com.supplychain.module.sales.support;

import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.sales.dto.SaleOrderDTO;
import com.supplychain.module.sales.dto.SaleReturnDTO;
import com.supplychain.module.sales.entity.SaleOrder;
import com.supplychain.module.sales.entity.SaleOrderItem;
import com.supplychain.module.sales.entity.SaleReturnItem;
import com.supplychain.module.sales.entity.SaleReturnOrder;
import com.supplychain.module.wms.dto.InventoryMoveResult;
import com.supplychain.module.wms.dto.WmsInventoryMoveDTO;
import com.supplychain.module.wms.dto.WmsStockRestoreDTO;
import com.supplychain.module.wms.support.InventoryMovementSupport;
import com.supplychain.module.wms.support.WmsStockRestoreSupport;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 销售单据到库存流水的翻译
 * 销售出库、退货入库、作废回滚都从这里走，保证流水类型与数量方向只有一处定义
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@Component
@RequiredArgsConstructor
public class SalesSupport {

    private final InventoryMovementSupport inventoryMovementSupport;
    private final WmsStockRestoreSupport stockRestoreSupport;

    /**
     * 销售出库：扣减门店仓并返回本次出库成本，成本直接落到销售明细
     */
    public InventoryMoveResult moveSaleOut(SaleOrder order, SaleOrderItem item, Long operatorId, String operatorName) {
        String changeType = StatusEnum.WmsChangeType.SALES_OUT.getValue();
        return inventoryMovementSupport.moveWithCost(WmsInventoryMoveDTO.builder()
                .warehouseId(order.getWarehouseId())
                .storeId(order.getStoreId())
                .productId(item.getProductId())
                .productCode(item.getProductCode())
                .productName(item.getProductName())
                .specification(item.getSpecification())
                .unit(item.getUnit())
                .changeType(changeType)
                .changeQty(item.getQty().negate())
                .sourceType(SaleConstants.LOG_SOURCE_ORDER)
                .sourceId(order.getId())
                .sourceNo(order.getSaleNo())
                // 出库流水要挂到销售明细，退货与作废才能按原批次逐条回补
                .sourceItemId(item.getId())
                .operatorId(operatorId)
                .operatorName(operatorName)
                .operateTime(LocalDateTime.now())
                .remark(StatusEnum.WmsChangeType.getLabel(changeType))
                .build());
    }

    /**
     * 销售退货入库：按原销售明细当初消耗的批次回补，成本取各批次出库时的均价；
     * 存量流水额度未核实时剩余数量按原明细成本单价补进未分批库存行
     */
    public void moveSaleReturn(Long warehouseId, SaleReturnOrder order, SaleReturnItem item,
                               Long operatorId, String operatorName) {
        stockRestoreSupport.restore(WmsStockRestoreDTO.builder()
                .warehouseId(warehouseId)
                .storeId(order.getStoreId())
                .productId(item.getProductId())
                .productCode(item.getProductCode())
                .productName(item.getProductName())
                .specification(item.getSpecification())
                .unit(item.getUnit())
                .changeType(StatusEnum.WmsChangeType.SALES_RETURN_IN.getValue())
                .unitCost(item.getCostUnit())
                .originSourceType(SaleConstants.LOG_SOURCE_ORDER)
                .originSourceId(order.getSaleOrderId())
                .originSourceItemId(item.getSaleItemId())
                .restoreSourceType(SaleConstants.LOG_SOURCE_RETURN)
                .restoreSourceId(order.getId())
                .restoreSourceNo(order.getReturnNo())
                .restoreSourceItemId(item.getId())
                .actionKey(returnActionKey(order, item))
                .requestedQty(item.getQty())
                .operatorId(operatorId)
                .operatorName(operatorName)
                .operateTime(LocalDateTime.now())
                .build());
    }

    /**
     * 销售单作废：把原销售明细消耗过的批次逐条加回，成本取原流水快照
     */
    public void reverseSale(SaleOrder order, SaleOrderItem item, Long operatorId, String operatorName) {
        stockRestoreSupport.restore(WmsStockRestoreDTO.builder()
                .warehouseId(order.getWarehouseId())
                .storeId(order.getStoreId())
                .productId(item.getProductId())
                .productCode(item.getProductCode())
                .productName(item.getProductName())
                .specification(item.getSpecification())
                .unit(item.getUnit())
                .changeType(StatusEnum.WmsChangeType.OUTBOUND_CANCEL_IN.getValue())
                .originSourceType(SaleConstants.LOG_SOURCE_ORDER)
                .originSourceId(order.getId())
                .originSourceItemId(item.getId())
                .restoreSourceType(SaleConstants.LOG_SOURCE_ORDER)
                .restoreSourceId(order.getId())
                .restoreSourceNo(order.getSaleNo())
                .restoreSourceItemId(item.getId())
                .actionKey(SaleConstants.LOG_SOURCE_ORDER + ":" + order.getId() + ":" + item.getId() + ":cancel")
                .requestedQty(item.getQty())
                .operatorId(operatorId)
                .operatorName(operatorName)
                .operateTime(LocalDateTime.now())
                .build());
    }

    /**
     * 退货与退货作废共用同一动作键：作废时凭它找回当初登记的恢复动作
     */
    private String returnActionKey(SaleReturnOrder order, SaleReturnItem item) {
        return SaleConstants.LOG_SOURCE_RETURN + ":" + order.getId() + ":" + item.getId() + ":return";
    }

    /**
     * 门店端响应抹掉成本与毛利，销售单列表与详情共用同一出口，新增成本字段时不会漏
     */
    public static void maskCost(SaleOrderDTO dto) {
        if (dto == null) {
            return;
        }
        dto.setTotalCostAmount(null);
        if (dto.getItems() != null) {
            dto.getItems().forEach(item -> {
                item.setCostUnit(null);
                item.setCostAmount(null);
            });
        }
    }

    public static void maskOrderCost(List<SaleOrderDTO> dtos) {
        if (dtos != null) {
            dtos.forEach(SalesSupport::maskCost);
        }
    }

    public static void maskCost(SaleReturnDTO dto) {
        if (dto == null) {
            return;
        }
        dto.setTotalCostAmount(null);
        if (dto.getItems() != null) {
            dto.getItems().forEach(item -> {
                item.setCostUnit(null);
                item.setCostAmount(null);
            });
        }
    }

    public static void maskReturnCost(List<SaleReturnDTO> dtos) {
        if (dtos != null) {
            dtos.forEach(SalesSupport::maskCost);
        }
    }

    /**
     * 退货作废：把当初补回的原批次按同一批次再出库，并归还原出库流水额度。
     * 额度不归还的话，之后作废原销售单会少补回这部分库存；批次在期间已被卖掉时按可用量兜底
     */
    public void reverseReturn(Long warehouseId, SaleReturnOrder order, SaleReturnItem item,
                              Long operatorId, String operatorName) {
        stockRestoreSupport.reverseRestore(WmsStockRestoreDTO.builder()
                .warehouseId(warehouseId)
                .storeId(order.getStoreId())
                .productId(item.getProductId())
                .productCode(item.getProductCode())
                .productName(item.getProductName())
                .specification(item.getSpecification())
                .unit(item.getUnit())
                .changeType(StatusEnum.WmsChangeType.INBOUND_CANCEL_OUT.getValue())
                .restoreSourceType(SaleConstants.LOG_SOURCE_RETURN)
                .restoreSourceId(order.getId())
                .restoreSourceNo(order.getReturnNo())
                .restoreSourceItemId(item.getId())
                .actionKey(returnActionKey(order, item))
                .requestedQty(item.getQty())
                .operatorId(operatorId)
                .operatorName(operatorName)
                .operateTime(LocalDateTime.now())
                .build());
    }
}
