package com.supplychain.module.sales.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 销售单
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@Data
@Schema(description = "销售单")
public class SaleOrderDTO {

    @Schema(description = "销售单ID")
    private Long id;

    @Schema(description = "销售单号")
    private String saleNo;

    @Schema(description = "门店ID")
    private Long storeId;

    @Schema(description = "门店名称")
    private String storeName;

    @Schema(description = "出库门店仓ID")
    private Long warehouseId;

    @Schema(description = "销售业务时间，毛利按此归期")
    private LocalDateTime saleTime;

    @Schema(description = "来源：manual-总部代登记 store-门店登记 import-外部导入")
    private String sourceType;

    @Schema(description = "外部单号，导入幂等键")
    private String externalNo;

    @Schema(description = "状态：0-生效 1-已作废")
    private String status;

    @Schema(description = "销售数量合计")
    private BigDecimal totalQty;

    @Schema(description = "折前金额合计")
    private BigDecimal grossAmount;

    @Schema(description = "折扣合计")
    private BigDecimal discountAmount;

    @Schema(description = "净销售额")
    private BigDecimal netAmount;

    @Schema(description = "销售成本合计")
    private BigDecimal totalCostAmount;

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

    @Schema(description = "销售明细，仅详情接口返回")
    private List<SaleOrderItemDTO> items;
}
