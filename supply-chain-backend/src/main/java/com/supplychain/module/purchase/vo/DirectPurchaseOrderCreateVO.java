package com.supplychain.module.purchase.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import lombok.Data;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.List;

/**
 * 直接询价模式生成采购单请求 VO
 * 中标后手动填写各门店的要货数量，生成采购订单
 *
 * @author supply-chain
 * @since 2026-06-12
 */
@Data
@Schema(description = "直接询价模式生成采购单请求")
public class DirectPurchaseOrderCreateVO {

    @NotNull(message = "询价单ID不能为空")
    @Schema(description = "询价单ID", required = true)
    private Long inquiryId;

    @Min(value = 0, message = "配送模式仅支持0-直配/1-集采集配")
    @Max(value = 1, message = "配送模式仅支持0-直配/1-集采集配")
    @Schema(description = "配送模式: 0-直配 1-集采集配", example = "0")
    private Integer deliveryMode = 0;

    @Min(value = 0, message = "越库标识仅支持0-否/1-是")
    @Max(value = 1, message = "越库标识仅支持0-否/1-是")
    @Schema(description = "是否越库分拣: 0-否 1-是", example = "0")
    private Integer crossDock = 0;

    @Valid
    @NotNull(message = "门店数量明细不能为空")
    @Schema(description = "门店要货数量明细", required = true)
    private List<StoreQuantityItem> storeQuantities;

    @Valid
    @Schema(description = "下单前需要同步的采购价，可为空")
    private List<PurchasePriceUpdateItem> priceUpdates;

    /**
     * 门店数量明细项
     */
    @Data
    @Schema(description = "门店要货数量明细项")
    public static class StoreQuantityItem {

        @NotNull(message = "报价明细ID不能为空")
        @Schema(description = "报价明细ID（quote_item.id）", required = true)
        private Long quoteItemId;

        @NotNull(message = "门店ID不能为空")
        @Schema(description = "门店ID", required = true)
        private Long storeId;

        @NotNull(message = "要货数量不能为空")
        @DecimalMin(value = "0.01", message = "要货数量必须大于0")
        @Schema(description = "要货数量", required = true)
        private BigDecimal quantity;

        @DecimalMin(value = "0.01", message = "协商单价必须大于0")
        @Schema(description = "采购单价（协商后价格），不传则使用报价单价")
        private BigDecimal purchasePrice;
    }
}
