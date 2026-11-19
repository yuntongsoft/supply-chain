package com.supplychain.module.wms.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 出库单
 *
 * @author supply-chain
 * @since 2026-11-19
 */
@Data
@Schema(description = "出库单")
public class WmsOutboundOrderDTO {

    @Schema(description = "出库单ID")
    private Long id;

    @Schema(description = "出库单号")
    private String outboundNo;

    @Schema(description = "仓库ID")
    private Long warehouseId;

    @Schema(description = "门店ID")
    private Long storeId;

    @Schema(description = "门店名称，仅管理端跨门店查询时回填")
    private String storeName;

    @Schema(description = "出库类型：1-采购退货 3-其他出库 4-报损出库 5-领用出库，字典 wms_outbound_type")
    private String outboundType;

    @Schema(description = "来源单据类型：manual-总部代登记 store_submit-门店发起")
    private String sourceType;

    @Schema(description = "来源单号，采购退货为采购单号")
    private String sourceNo;

    @Schema(description = "采购单ID")
    private Long orderId;

    @Schema(description = "供应商ID")
    private Long supplierId;

    @Schema(description = "供应商名称")
    private String supplierName;

    @Schema(description = "出库数量合计。商品单位不统一，界面不作展示，请查明细")
    private BigDecimal totalQty;

    @Schema(description = "出库金额合计")
    private BigDecimal totalAmount;

    @Schema(description = "出库时间，审核通过时为 null")
    private LocalDateTime outboundTime;

    @Schema(description = "状态：0-待审核 1-已出库 2-已驳回 3-已作废，字典 wms_outbound_status")
    private String status;

    @Schema(description = "登记时间，待审核与驳回单据没有出库时间，界面用它兜底")
    private LocalDateTime createTime;

    @Schema(description = "发起人名称")
    private String operatorName;

    @Schema(description = "审核人名称")
    private String auditName;

    @Schema(description = "审核时间")
    private LocalDateTime auditTime;

    @Schema(description = "审核意见，驳回时必填")
    private String auditRemark;

    @Schema(description = "证据图片文件ID的JSON数组字符串")
    private String evidenceImages;

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "出库明细，仅详情接口返回")
    private List<WmsOutboundItemDTO> items;
}
