package com.supplychain.module.purchase.dto;

import com.baomidou.mybatisplus.annotation.TableField;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * 采购单明细 DTO（管理端）
 *
 * @author supply-chain
 * @since 2026-06-10
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "采购单明细")
public class PurchaseOrderItemAdminDTO {

    @Schema(description = "明细ID")
    private Long id;

    @Schema(description = "采购单ID")
    private Long orderId;

    @Schema(description = "门店ID")
    private Long storeId;

    @Schema(description = "门店名称")
    private String storeName;

    @Schema(description = "门店地址")
    private String storeAddress;

    @Schema(description = "商品ID")
    private Long productId;

    @Schema(description = "商品名称")
    private String productName;

    @Schema(description = "商品编码")
    private String productCode;

    @Schema(description = "规格")
    private String specification;

    @Schema(description = "单位")
    private String unit;

    @Schema(description = "数量")
    private BigDecimal quantity;

    @Schema(description = "单价")
    private BigDecimal unitPrice;

    @Schema(description = "小计")
    private BigDecimal subtotal;

    /**
     * 配货状态（0-待收货，1-已收货，2.部分收货 3.异常）
     */
    @Schema(description = "配货状态")
    private String pickingStatus;
}
