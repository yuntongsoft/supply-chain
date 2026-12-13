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
import com.supplychain.module.wms.support.InventoryMovementSupport;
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
     * 销售退货入库：按原销售明细的成本单价回补库存
     */
    public void moveSaleReturn(Long warehouseId, SaleReturnOrder order, SaleReturnItem item,
                               Long operatorId, String operatorName) {
        String changeType = StatusEnum.WmsChangeType.SALES_RETURN_IN.getValue();
        inventoryMovementSupport.move(WmsInventoryMoveDTO.builder()
                .warehouseId(warehouseId)
                .storeId(order.getStoreId())
                .productId(item.getProductId())
                .productCode(item.getProductCode())
                .productName(item.getProductName())
                .specification(item.getSpecification())
                .unit(item.getUnit())
                .changeType(changeType)
                .changeQty(item.getQty())
                .unitCost(item.getCostUnit())
                .sourceType(SaleConstants.LOG_SOURCE_RETURN)
                .sourceId(order.getId())
                .sourceNo(order.getReturnNo())
                .operatorId(operatorId)
                .operatorName(operatorName)
                .operateTime(LocalDateTime.now())
                .remark(StatusEnum.WmsChangeType.getLabel(changeType))
                .build());
    }

    /**
     * 销售单作废：按原销售数量写「出库作废回滚」，成本取作废时点的移动加权均价
     */
    public void reverseSale(SaleOrder order, SaleOrderItem item, Long operatorId, String operatorName) {
        String changeType = StatusEnum.WmsChangeType.OUTBOUND_CANCEL_IN.getValue();
        inventoryMovementSupport.move(WmsInventoryMoveDTO.builder()
                .warehouseId(order.getWarehouseId())
                .storeId(order.getStoreId())
                .productId(item.getProductId())
                .productCode(item.getProductCode())
                .productName(item.getProductName())
                .specification(item.getSpecification())
                .unit(item.getUnit())
                .changeType(changeType)
                .changeQty(item.getQty())
                .sourceType(SaleConstants.LOG_SOURCE_ORDER)
                .sourceId(order.getId())
                .sourceNo(order.getSaleNo())
                .operatorId(operatorId)
                .operatorName(operatorName)
                .operateTime(LocalDateTime.now())
                .remark(StatusEnum.WmsChangeType.getLabel(changeType))
                .build());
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
     * 销售退货单作废：把退回的货再出库，按当前移动加权均价计价
     */
    public void reverseReturn(Long warehouseId, SaleReturnOrder order, SaleReturnItem item,
                              Long operatorId, String operatorName) {
        String changeType = StatusEnum.WmsChangeType.INBOUND_CANCEL_OUT.getValue();
        inventoryMovementSupport.move(WmsInventoryMoveDTO.builder()
                .warehouseId(warehouseId)
                .storeId(order.getStoreId())
                .productId(item.getProductId())
                .productCode(item.getProductCode())
                .productName(item.getProductName())
                .specification(item.getSpecification())
                .unit(item.getUnit())
                .changeType(changeType)
                .changeQty(item.getQty().negate())
                .sourceType(SaleConstants.LOG_SOURCE_RETURN)
                .sourceId(order.getId())
                .sourceNo(order.getReturnNo())
                .operatorId(operatorId)
                .operatorName(operatorName)
                .operateTime(LocalDateTime.now())
                .remark(StatusEnum.WmsChangeType.getLabel(changeType))
                .build());
    }
}
