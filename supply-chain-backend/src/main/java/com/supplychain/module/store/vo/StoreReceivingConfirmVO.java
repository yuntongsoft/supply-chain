package com.supplychain.module.store.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 门店确认收货请求 VO
 *
 * @author supply-chain
 * @since 2026-06-12
 */
@Data
@Schema(description = "门店确认收货请求")
public class StoreReceivingConfirmVO {

    @Valid
    @NotEmpty(message = "收货明细不能为空")
    @Schema(description = "实收数量列表", required = true)
    private List<ItemQuantityVO> items;

    @Schema(description = "备注")
    private String remark;

    @Data
    @Schema(description = "商品实收数量")
    public static class ItemQuantityVO {
        @NotNull(message = "采购单明细ID不能为空")
        @Schema(description = "采购单明细ID", required = true)
        private Long orderItemId;

        @NotNull(message = "实收数量不能为空")
        @DecimalMin(value = "0", message = "实收数量不能小于 0")
        @Schema(description = "实收数量", required = true)
        private BigDecimal receivedQuantity;

        @Schema(description = "是否合格：QUALIFIED-合格，UNQUALIFIED-不合格")
        private String qualityStatus;

        @DecimalMin(value = "0", message = "破损数量不能小于 0")
        @Schema(description = "破损数量")
        private BigDecimal damagedQuantity;

        @Schema(description = "差异原因（短缺/破损/过期/质量不符/其他）")
        private String diffReason;
    }
}
