package com.supplychain.module.store.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import jakarta.validation.constraints.NotEmpty;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 门店要货单创建请求 VO
 *
 * @author supply-chain
 * @since 2026-06-12
 */
@Data
@Schema(description = "门店要货单创建请求")
public class StorePurchaseRequestCreateVO {

    @Schema(description = "期望到货时间")
    private LocalDateTime expectedArrivalTime;

    @Schema(description = "紧急程度：NORMAL-普通，URGENT-紧急")
    private String urgentLevel;

    @Schema(description = "备注")
    private String remark;

    @NotEmpty(message = "商品明细不能为空")
    @Schema(description = "商品明细列表", required = true)
    private List<ItemVO> items;

    @Data
    @Schema(description = "商品明细项")
    public static class ItemVO {
        @Schema(description = "商品ID", required = true)
        private Long productId;

        @Schema(description = "数量", required = true)
        private BigDecimal quantity;

        @Schema(description = "补货建议行 ID，从建议填充时带回")
        private Long suggestionId;

        @Schema(description = "备注")
        private String remark;
    }
}
