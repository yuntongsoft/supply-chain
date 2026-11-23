package com.supplychain.module.wms.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 调拨单实体类，对应 wms_transfer_order 表
 * 审核通过时同一事务内完成调出扣减、调入在途入账，并成对生成出库单与入库单；
 * 调入店确认收货只释放在途占用，完成单据
 *
 * @author supply-chain
 * @since 2026-11-23
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("wms_transfer_order")
public class WmsTransferOrder extends BaseEntity {

    /**
     * 调拨单号，前缀 TR
     */
    @TableField("transfer_no")
    private String transferNo;

    /**
     * 调拨类型：0-门店配送 2-调拨出库，与 StatusEnum.WmsTransferType 一致
     */
    @TableField("transfer_type")
    private String transferType;

    /**
     * 来源：manual-总部代登记 store_submit-门店发起
     */
    @TableField("source_type")
    private String sourceType;

    /**
     * 调出门店ID（关联store）
     */
    @TableField("from_store_id")
    private Long fromStoreId;

    /**
     * 调出门店仓ID（关联wms_warehouse）
     */
    @TableField("from_warehouse_id")
    private Long fromWarehouseId;

    /**
     * 调入门店ID（关联store）
     */
    @TableField("to_store_id")
    private Long toStoreId;

    /**
     * 调入门店仓ID（关联wms_warehouse），在途占用落在该仓库的库存行上
     */
    @TableField("to_warehouse_id")
    private Long toWarehouseId;

    /**
     * 调拨商品项数，即明细行数
     */
    @TableField("total_items")
    private Integer totalItems;

    /**
     * 调拨数量合计。商品单位不统一，仅作账面登记
     */
    @TableField("total_qty")
    private BigDecimal totalQty;

    /**
     * 调拨金额合计，逐条明细「调拨数量×单价」累加
     */
    @TableField("total_amount")
    private BigDecimal totalAmount;

    /**
     * 状态：0-待审核 1-待收货 2-已完成 3-已驳回 4-已作废，与 StatusEnum.WmsTransferStatus 一致
     */
    @TableField("status")
    private String status;

    /**
     * 审核通过时生成的调出出库单ID
     */
    @TableField("outbound_id")
    private Long outboundId;

    /**
     * 调出出库单号
     */
    @TableField("outbound_no")
    private String outboundNo;

    /**
     * 审核通过时生成的调入入库单ID（待收货）
     */
    @TableField("inbound_id")
    private Long inboundId;

    /**
     * 调入入库单号
     */
    @TableField("inbound_no")
    private String inboundNo;

    /**
     * 审核通过、两侧入账时间
     */
    @TableField("transfer_time")
    private LocalDateTime transferTime;

    /**
     * 调入店确认收货时间
     */
    @TableField("receive_time")
    private LocalDateTime receiveTime;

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
     * 收货人ID
     */
    @TableField("receive_operator_id")
    private Long receiveOperatorId;

    /**
     * 收货人名称
     */
    @TableField("receive_operator_name")
    private String receiveOperatorName;

    /**
     * 备注
     */
    @TableField("remark")
    private String remark;
}
