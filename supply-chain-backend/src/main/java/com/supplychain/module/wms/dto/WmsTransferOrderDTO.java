package com.supplychain.module.wms.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 调拨单
 *
 * @author supply-chain
 * @since 2026-11-23
 */
@Data
@Schema(description = "调拨单")
public class WmsTransferOrderDTO {

    @Schema(description = "调拨单ID")
    private Long id;

    @Schema(description = "调拨单号")
    private String transferNo;

    @Schema(description = "调拨类型：0-门店配送 2-调拨出库，字典 wms_transfer_type")
    private String transferType;

    @Schema(description = "来源：manual-总部代登记 store_submit-门店发起")
    private String sourceType;

    @Schema(description = "调出门店ID")
    private Long fromStoreId;

    @Schema(description = "调出门店名称")
    private String fromStoreName;

    @Schema(description = "调入门店ID")
    private Long toStoreId;

    @Schema(description = "调入门店名称")
    private String toStoreName;

    @Schema(description = "调拨商品项数")
    private Integer totalItems;

    @Schema(description = "调拨数量合计。商品单位不统一，界面不作展示，请查明细")
    private BigDecimal totalQty;

    @Schema(description = "调拨金额合计")
    private BigDecimal totalAmount;

    @Schema(description = "状态：0-待审核 1-待收货 2-已完成 3-已驳回 4-已作废，字典 wms_transfer_status")
    private String status;

    @Schema(description = "调出出库单号，审核通过后生成")
    private String outboundNo;

    @Schema(description = "调入入库单号，审核通过后生成")
    private String inboundNo;

    @Schema(description = "审核通过、两侧入账时间")
    private LocalDateTime transferTime;

    @Schema(description = "调入店确认收货时间")
    private LocalDateTime receiveTime;

    @Schema(description = "登记时间，待审核单没有审核时间，界面用它兜底")
    private LocalDateTime createTime;

    @Schema(description = "发起人名称")
    private String operatorName;

    @Schema(description = "审核人名称")
    private String auditName;

    @Schema(description = "审核时间")
    private LocalDateTime auditTime;

    @Schema(description = "审核意见，驳回时必填")
    private String auditRemark;

    @Schema(description = "收货人名称")
    private String receiveOperatorName;

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "调拨明细，仅详情接口返回")
    private List<WmsTransferItemDTO> items;
}
