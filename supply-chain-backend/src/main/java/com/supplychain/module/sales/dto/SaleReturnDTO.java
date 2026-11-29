package com.supplychain.module.sales.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 销售退货单
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@Data
@Schema(description = "销售退货单")
public class SaleReturnDTO {

    @Schema(description = "退货单ID")
    private Long id;

    @Schema(description = "退货单号")
    private String returnNo;

    @Schema(description = "门店ID")
    private Long storeId;

    @Schema(description = "门店名称")
    private String storeName;

    @Schema(description = "原销售单ID")
    private Long saleOrderId;

    @Schema(description = "原销售单号")
    private String saleNo;

    @Schema(description = "退货业务时间，毛利按此归期")
    private LocalDateTime returnTime;

    @Schema(description = "状态：0-生效 1-已作废")
    private String status;

    @Schema(description = "退货数量合计")
    private BigDecimal totalQty;

    @Schema(description = "退款金额")
    private BigDecimal refundAmount;

    @Schema(description = "退货成本合计")
    private BigDecimal totalCostAmount;

    @Schema(description = "退货原因")
    private String reason;

    @Schema(description = "登记人名称")
    private String operatorName;

    @Schema(description = "登记时间")
    private LocalDateTime createTime;

    @Schema(description = "作废时间")
    private LocalDateTime voidTime;

    @Schema(description = "作废人名称")
    private String voidName;

    @Schema(description = "作废原因")
    private String voidReason;

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "退货明细，仅详情接口返回")
    private List<SaleReturnItemDTO> items;
}
