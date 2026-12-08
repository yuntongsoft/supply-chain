package com.supplychain.module.purchase.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 总部直接采购建单入参：不经询价，按已审核要货单带出的需求直接建单，提交后落在待审核；
 * 编辑待审核单沿用同一形制，明细按整单替换处理
 *
 * @author supply-chain
 * @since 2026-12-08
 */
@Data
@Schema(description = "直接采购建单/改单请求")
public class ManualPurchaseOrderVO {

    @NotNull(message = "供应商不能为空")
    @Schema(description = "供应商ID", required = true)
    private Long supplierId;

    @Schema(description = "期望到货时间，可为空")
    private LocalDateTime deliveryTime;

    @Size(max = 500, message = "采购说明不能超过500个字符")
    @Schema(description = "备注")
    private String remark;

    @Valid
    @NotEmpty(message = "请至少选择一条采购商品")
    @Schema(description = "采购明细，每行对应一条需求汇总明细", required = true)
    private List<Item> items;

    @Data
    @Schema(description = "采购明细行")
    public static class Item {

        @NotNull(message = "需求明细不能为空")
        @Schema(description = "需求汇总明细ID", required = true)
        private Long aggItemId;

        @NotNull(message = "采购数量不能为空")
        @DecimalMin(value = "0.01", message = "采购数量必须大于0")
        @Schema(description = "采购数量", required = true)
        private BigDecimal quantity;

        @NotNull(message = "采购单价不能为空")
        @DecimalMin(value = "0.01", message = "采购单价必须大于0")
        @Schema(description = "采购单价，即后续入库的成本单价", required = true)
        private BigDecimal unitPrice;
    }
}
