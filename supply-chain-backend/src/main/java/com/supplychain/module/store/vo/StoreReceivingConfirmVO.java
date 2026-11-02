package com.supplychain.module.store.vo;

import io.swagger.v3.oas.annotations.media.Schema;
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

    @Schema(description = "实收数量列表", required = true)
    private List<ItemQuantityVO> items;

    @Schema(description = "备注")
    private String remark;

    @Data
    @Schema(description = "商品实收数量")
    public static class ItemQuantityVO {
        @Schema(description = "采购单明细ID", required = true)
        private Long orderItemId;

        @Schema(description = "实收数量", required = true)
        private BigDecimal receivedQuantity;

        @Schema(description = "是否合格：QUALIFIED-合格，UNQUALIFIED-不合格")
        private String qualityStatus;

        @Schema(description = "破损数量")
        private BigDecimal damagedQuantity;

        @Schema(description = "差异原因（短缺/破损/过期/质量不符/其他）")
        private String diffReason;
    }
}
