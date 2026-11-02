package com.supplychain.module.supplier.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 供应商配货请求 VO
 *
 * @author supply-chain
 * @since 2026-06-15
 */
@Data
@Schema(description = "供应商配货请求")
public class SupplierPickingVO {

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "配货明细，记录每条采购明细的实际发货数量")
    private List<PickingItemVO> items;

    @Data
    @Schema(description = "配货明细")
    public static class PickingItemVO {

        @Schema(description = "采购单明细ID")
        private Long purchaseOrderItemId;

        @Schema(description = "实际发货数量")
        private BigDecimal actualShippedQuantity;
    }
}
