package com.supplychain.module.purchase.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.module.purchase.dto.PurchaseOrderAdminDTO;
import com.supplychain.module.purchase.dto.PurchaseOrderItemAdminDTO;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 采购单管理端 DTO 转换与查询条件构建
 *
 * @author supply-chain
 * @since 2026-11-05
 */
@Component
@RequiredArgsConstructor
public class PurchaseOrderConverter {

    /**
     * 构建采购单查询条件
     */
    public LambdaQueryWrapper<PurchaseOrder> buildPurchaseOrderWrapper(String status, String statuses, String keyword,
                                                                       String createTimeStart, String createTimeEnd,
                                                                       Long supplierId) {
        List<String> statusList = statuses == null || statuses.isBlank()
                ? Collections.emptyList()
                : Arrays.stream(statuses.split(","))
                        .map(String::trim)
                        .filter(s -> !s.isEmpty())
                        .collect(Collectors.toList());
        return new LambdaQueryWrapper<PurchaseOrder>()
                .eq(status != null && !status.isEmpty(), PurchaseOrder::getStatus, status)
                .in(!statusList.isEmpty(), PurchaseOrder::getStatus, statusList)
                .eq(supplierId != null, PurchaseOrder::getSupplierId, supplierId)
                .like(keyword != null && !keyword.isEmpty(), PurchaseOrder::getOrderNo, keyword)
                .ge(createTimeStart != null && !createTimeStart.isEmpty(), PurchaseOrder::getCreateTime, createTimeStart)
                .le(createTimeEnd != null && !createTimeEnd.isEmpty(), PurchaseOrder::getCreateTime, createTimeEnd + " 23:59:59")
                .orderByDesc(PurchaseOrder::getCreateTime);
    }

    /**
     * 转换为管理端DTO
     */
    public PurchaseOrderAdminDTO convertToAdminDTO(PurchaseOrder order, List<PurchaseOrderItem> items) {
        List<PurchaseOrderItemAdminDTO> itemDTOs = items.stream()
                .map(this::convertToItemAdminDTO)
                .collect(Collectors.toList());

        return PurchaseOrderAdminDTO.builder()
                .id(order.getId())
                .orderNo(order.getOrderNo())
                .inquiryId(order.getInquiryId())
                .quoteId(order.getQuoteId())
                .supplierId(order.getSupplierId())
                .supplierName(order.getSupplierName())
                .totalAmount(order.getTotalAmount())
                .status(order.getStatus())
                .createTime(order.getCreateTime() != null ? order.getCreateTime() : LocalDateTime.now()) // NPE保护
                .updateTime(order.getUpdateTime() != null ? order.getUpdateTime() : LocalDateTime.now()) // NPE保护
                .remark(order.getRemark())
                .deliveryTime(order.getDeliveryTime())
                .operatorName(order.getOperatorName())
                .auditName(order.getAuditName())
                .auditTime(order.getAuditTime())
                .auditRemark(order.getAuditRemark())
                .items(itemDTOs)
                .build();
    }

    /**
     * 转换采购单明细为DTO
     */
    public PurchaseOrderItemAdminDTO convertToItemAdminDTO(PurchaseOrderItem item) {
        return PurchaseOrderItemAdminDTO.builder()
                .id(item.getId())
                .orderId(item.getOrderId())
                .storeId(item.getStoreId())
                .storeName(item.getStoreName())
                .storeAddress(item.getStoreAddress())
                .productId(item.getProductId())
                .productName(item.getProductName())
                .productCode(item.getProductCode())
                .specification(item.getSpecification())
                .unit(item.getUnit())
                .quantity(item.getQuantity())
                .unitPrice(item.getUnitPrice())
                .subtotal(item.getSubtotal())
                .pickingStatus(item.getPickingStatus())
                .build();
    }
}
