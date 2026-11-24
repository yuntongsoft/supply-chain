package com.supplychain.module.wms.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 入库单
 *
 * @author supply-chain
 * @since 2026-11-18
 */
@Data
@Schema(description = "入库单")
public class WmsInboundOrderDTO {

    @Schema(description = "入库单ID")
    private Long id;

    @Schema(description = "入库单号")
    private String inboundNo;

    @Schema(description = "仓库ID")
    private Long warehouseId;

    @Schema(description = "门店ID")
    private Long storeId;

    @Schema(description = "门店名称，仅管理端跨门店查询时回填")
    private String storeName;

    @Schema(description = "入库类型：1-采购入库 2-退货入库 3-盘盈入库 4-调拨入库 5-期初入库 6-其他入库，字典 wms_inbound_type")
    private String inboundType;

    @Schema(description = "来源单据类型：receiving_record-门店收货记录 init-期初回补 manual-人工登记")
    private String sourceType;

    @Schema(description = "来源单据编号，采购收货场景为采购单号")
    private String sourceNo;

    @Schema(description = "采购单ID")
    private Long orderId;

    @Schema(description = "供应商名称")
    private String supplierName;

    @Schema(description = "合格入库数量合计。商品单位不统一，界面不作展示，请查明细")
    private BigDecimal totalQty;

    @Schema(description = "入库金额合计")
    private BigDecimal totalAmount;

    @Schema(description = "入库时间，调拨入库待收货时为 null")
    private LocalDateTime inboundTime;

    @Schema(description = "登记时间，待收货单没有入库时间，界面用它兜底")
    private LocalDateTime createTime;

    @Schema(description = "状态：0-待收货 2-已入库 3-已作废，字典 wms_inbound_status")
    private String status;

    @Schema(description = "操作人名称")
    private String operatorName;

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "入库明细，仅详情接口返回")
    private List<WmsInboundItemDTO> items;
}
