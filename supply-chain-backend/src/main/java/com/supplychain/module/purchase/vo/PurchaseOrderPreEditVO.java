package com.supplychain.module.purchase.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.List;

/**
 * 采购单预编辑更新请求
 *
 * @author supply-chain
 * @since 2026-06-18
 */
@Data
@Schema(description = "采购单预编辑更新请求")
public class PurchaseOrderPreEditVO {

    @NotNull(message = "采购单ID不能为空")
    @Schema(description = "采购单ID", required = true)
    private Long orderId;

    @Schema(description = "预计到货时间(ISO 8601格式)")
    private String expectedDate;

    @Schema(description = "备注说明")
    private String remark;

    @Schema(description = "商品明细列表(包含修改后的单价)")
    private List<ItemVO> items;

    /** 按 AI 采购单草稿下单时带回，纯人工建单不传 */
    @Schema(description = "AI 草稿任务ID，用于回写采纳")
    private Long aiTaskId;

    @Data
    @Schema(description = "商品明细项")
    public static class ItemVO {
        @NotNull(message = "明细ID不能为空")
        @Schema(description = "明细ID", required = true)
        private Long id;

        @Schema(description = "采购单价")
        private BigDecimal unitPrice;
    }
}
