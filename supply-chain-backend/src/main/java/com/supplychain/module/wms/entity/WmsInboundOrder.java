package com.supplychain.module.wms.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 入库单实体类，对应 wms_inbound_order 表
 * source_type + source_id 唯一，收货确认重复提交时靠唯一索引兜底
 *
 * @author supply-chain
 * @since 2026-11-18
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("wms_inbound_order")
public class WmsInboundOrder extends BaseEntity {

    /**
     * 入库单号：运行期为 IN+雪花ID，期初回补为 INIT+收货记录ID
     */
    @TableField("inbound_no")
    private String inboundNo;

    /**
     * 入库仓库ID（关联wms_warehouse），门店收货即入该门店的门店仓
     */
    @TableField("warehouse_id")
    private Long warehouseId;

    /**
     * 门店ID（关联store），冗余自仓库，便于门店端免联表查询
     */
    @TableField("store_id")
    private Long storeId;

    /**
     * 入库类型：1-采购入库 2-退货入库 3-盘盈入库 4-调拨入库 5-期初入库 6-其他入库，与 StatusEnum.WmsInboundType 一致
     */
    @TableField("inbound_type")
    private String inboundType;

    /**
     * 来源单据类型：receiving_record-门店收货记录 init-期初回补 manual-人工登记（预留）
     */
    @TableField("source_type")
    private String sourceType;

    /**
     * 来源单据ID，与 sourceType 组成唯一索引 uk_inbound_source，保证一条收货记录只入库一次
     */
    @TableField("source_id")
    private Long sourceId;

    /**
     * 来源单据编号，采购收货场景为采购单号
     */
    @TableField("source_no")
    private String sourceNo;

    /**
     * 采购单ID（关联purchase_order）
     */
    @TableField("order_id")
    private Long orderId;

    /**
     * 供应商ID（关联supplier）
     */
    @TableField("supplier_id")
    private Long supplierId;

    /**
     * 供应商名称快照，避免供应商改名后单据信息漂移
     */
    @TableField("supplier_name")
    private String supplierName;

    /**
     * 合格入库数量合计。商品单位不统一（斤/箱/罐），仅作账面登记，界面不展示该合计
     */
    @TableField("total_qty")
    private BigDecimal totalQty;

    /**
     * 入库金额合计，逐条明细「合格数量×采购单价」累加
     */
    @TableField("total_amount")
    private BigDecimal totalAmount;

    /**
     * 入库时间，取收货完成时间
     */
    @TableField("inbound_time")
    private LocalDateTime inboundTime;

    /**
     * 状态：0-待收货（调拨入库） 2-已入库 3-已作废，与 StatusEnum.WmsInboundStatus 一致
     */
    @TableField("status")
    private String status;

    /**
     * 操作人ID，取收货人
     */
    @TableField("operator_id")
    private Long operatorId;

    /**
     * 操作人名称，期初回补无收货人时为「系统回补」
     */
    @TableField("operator_name")
    private String operatorName;

    /**
     * 备注，取收货记录备注
     */
    @TableField("remark")
    private String remark;
}
