package com.supplychain.module.wms.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 盘点单
 *
 * @author supply-chain
 * @since 2026-11-21
 */
@Data
@Schema(description = "盘点单")
public class WmsStocktakeOrderDTO {

    @Schema(description = "盘点单ID")
    private Long id;

    @Schema(description = "盘点单号")
    private String stocktakeNo;

    @Schema(description = "仓库ID")
    private Long warehouseId;

    @Schema(description = "门店ID")
    private Long storeId;

    @Schema(description = "门店名称，仅管理端跨门店查询时回填")
    private String storeName;

    @Schema(description = "盘点类型：0-全盘（按在库商品自动生成明细）1-抽盘，字典 wms_stocktake_type")
    private String stocktakeType;

    @Schema(description = "来源：manual-总部代登记 store_submit-门店发起")
    private String sourceType;

    @Schema(description = "盘点商品项数")
    private Integer totalItems;

    @Schema(description = "未盘商品项数（全盘漏盘，按账面保留）")
    private Integer missedItems;

    @Schema(description = "有差异的商品项数")
    private Integer diffItems;

    @Schema(description = "盘盈金额合计")
    private BigDecimal profitAmount;

    @Schema(description = "盘亏金额合计，取绝对值")
    private BigDecimal lossAmount;

    @Schema(description = "差异金额净额 = 盘盈 - 盘亏")
    private BigDecimal diffAmount;

    @Schema(description = "现场清点日期")
    private LocalDate checkDate;

    @Schema(description = "差异生效时间，待审核时为 null")
    private LocalDateTime effectiveTime;

    @Schema(description = "状态：0-待审核 1-已生效 2-已驳回 3-已作废 4-盘点中，字典 wms_stocktake_status")
    private String status;

    @Schema(description = "登记时间，待审核与驳回单据没有生效时间，界面用它兜底")
    private LocalDateTime createTime;

    @Schema(description = "发起人名称")
    private String operatorName;

    @Schema(description = "审核人名称")
    private String auditName;

    @Schema(description = "审核时间")
    private LocalDateTime auditTime;

    @Schema(description = "审核意见，驳回时必填")
    private String auditRemark;

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "盘点明细，仅详情接口返回")
    private List<WmsStocktakeItemDTO> items;
}
