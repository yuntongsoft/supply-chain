package com.supplychain.module.sales.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 销售退货登记入参
 * 退货必须挂在原销售单上，按原销售明细行冲减收入与成本
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@Data
@Schema(description = "销售退货登记入参")
public class SaleReturnSaveVO {

    @Schema(description = "门店ID，管理端可不填，后端按原销售单的门店带出")
    private Long storeId;

    @Schema(description = "原销售单ID")
    private Long saleOrderId;

    @Schema(description = "退货业务时间，留空取当前时间；毛利按此归期")
    private LocalDateTime returnTime;

    @Schema(description = "退货原因")
    private String reason;

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "退货明细")
    private List<Item> items;

    /**
     * 退货明细行入参，商品与单价均由原销售明细带出
     */
    @Data
    @Schema(description = "退货明细行入参")
    public static class Item {

        @Schema(description = "原销售明细ID")
        private Long saleItemId;

        @Schema(description = "退货数量，需大于 0 且不超过原行可退数量")
        private BigDecimal qty;

        @Schema(description = "备注")
        private String remark;
    }
}
