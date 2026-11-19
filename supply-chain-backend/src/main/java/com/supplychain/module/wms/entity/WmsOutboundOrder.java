package com.supplychain.module.wms.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 出库单实体类，对应 wms_outbound_order 表
 * 出库为资产流出，单据经总部审核后才会扣减库存，审核动作以带状态条件的更新收口
 *
 * @author supply-chain
 * @since 2026-11-19
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("wms_outbound_order")
public class WmsOutboundOrder extends BaseEntity {

    /**
     * 出库单号，前缀 OB
     */
    @TableField("outbound_no")
    private String outboundNo;

    /**
     * 出库仓库ID（关联wms_warehouse），门店出库即出该门店的门店仓
     */
    @TableField("warehouse_id")
    private Long warehouseId;

    /**
     * 门店ID（关联store），冗余自仓库，便于门店端免联表查询
     */
    @TableField("store_id")
    private Long storeId;

    /**
     * 出库类型：0-门店配送 1-采购退货 2-调拨出库 3-其他出库 4-报损出库 5-领用出库，
     * 与 StatusEnum.WmsOutboundType 一致，0/2 归属调拨期暂不开放发起
     */
    @TableField("outbound_type")
    private String outboundType;

    /**
     * 来源单据类型：manual-总部代登记 store_submit-门店发起
     */
    @TableField("source_type")
    private String sourceType;

    /**
     * 来源单据编号
     */
    @TableField("source_no")
    private String sourceNo;

    /**
     * 采购单ID（关联purchase_order），采购退货必填，用于超退校验
     */
    @TableField("order_id")
    private Long orderId;

    /**
     * 供应商ID（关联supplier），采购退货必填
     */
    @TableField("supplier_id")
    private Long supplierId;

    /**
     * 供应商名称快照
     */
    @TableField("supplier_name")
    private String supplierName;

    /**
     * 出库数量合计。商品单位不统一，仅作账面登记
     */
    @TableField("total_qty")
    private BigDecimal totalQty;

    /**
     * 出库金额合计，逐条明细「出库数量×单价」累加
     */
    @TableField("total_amount")
    private BigDecimal totalAmount;

    /**
     * 出库时间，审核通过扣减库存时写入
     */
    @TableField("outbound_time")
    private LocalDateTime outboundTime;

    /**
     * 状态：0-待审核 1-已出库 2-已驳回 3-已作废，与 StatusEnum.WmsOutboundStatus 一致
     */
    @TableField("status")
    private String status;

    /**
     * 发起人ID
     */
    @TableField("operator_id")
    private Long operatorId;

    /**
     * 发起人名称
     */
    @TableField("operator_name")
    private String operatorName;

    /**
     * 审核人ID
     */
    @TableField("audit_id")
    private Long auditId;

    /**
     * 审核人名称
     */
    @TableField("audit_name")
    private String auditName;

    /**
     * 审核时间
     */
    @TableField("audit_time")
    private LocalDateTime auditTime;

    /**
     * 审核意见，驳回时必填
     */
    @TableField("audit_remark")
    private String auditRemark;

    /**
     * 证据图片，报损与门店发起的单据用相对路径数组保存
     */
    @TableField("evidence_images")
    private String evidenceImages;

    /**
     * 备注
     */
    @TableField("remark")
    private String remark;
}
