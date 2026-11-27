package com.supplychain.module.wms.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 盘点单实体类，对应 wms_stocktake_order 表
 * 盘点单登记现场清点结果，审核通过时按实时库存生成盘盈入库与盘亏出库流水，使账面回到实盘数量
 *
 * @author supply-chain
 * @since 2026-11-21
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("wms_stocktake_order")
public class WmsStocktakeOrder extends BaseEntity {

    /**
     * 盘点单号，前缀 PD
     */
    @TableField("stocktake_no")
    private String stocktakeNo;

    /**
     * 盘点仓库ID（关联wms_warehouse），门店盘点即盘该门店的门店仓
     */
    @TableField("warehouse_id")
    private Long warehouseId;

    /**
     * 门店ID（关联store），冗余自仓库，便于门店端免联表查询
     */
    @TableField("store_id")
    private Long storeId;

    /**
     * 盘点类型：0-全盘 1-抽盘，与 StatusEnum.WmsStocktakeType 一致；
     * 全盘按门店仓在库商品自动生成明细，抽盘只含现场登记的商品
     */
    @TableField("stocktake_type")
    private String stocktakeType;

    /**
     * 来源：manual-总部代登记 store_submit-门店发起
     */
    @TableField("source_type")
    private String sourceType;

    /**
     * 盘点商品项数，即明细行数
     */
    @TableField("total_items")
    private Integer totalItems;

    /**
     * 未盘商品项数：全盘漏盘按账面保留，实盘数量为空的明细行数，提交时回写
     */
    @TableField("missed_items")
    private Integer missedItems;

    /**
     * 有差异的商品项数，审核生效时按实时库存重算后回写
     */
    @TableField("diff_items")
    private Integer diffItems;

    /**
     * 盘盈金额合计（差异为正的商品），审核生效时按实时库存重算后回写
     */
    @TableField("profit_amount")
    private BigDecimal profitAmount;

    /**
     * 盘亏金额合计（差异为负的商品，取绝对值），审核生效时按实时库存重算后回写
     */
    @TableField("loss_amount")
    private BigDecimal lossAmount;

    /**
     * 差异金额净额 = 盘盈金额 - 盘亏金额
     */
    @TableField("diff_amount")
    private BigDecimal diffAmount;

    /**
     * 现场清点日期，由发起人在登记时填写
     */
    @TableField("check_date")
    private LocalDate checkDate;

    /**
     * 差异生效时刻，审核通过时写入，同时作为库存流水的业务时间
     */
    @TableField("effective_time")
    private LocalDateTime effectiveTime;

    /**
     * 状态：0-待审核 1-已生效 2-已驳回 3-已作废 4-盘点中，与 StatusEnum.WmsStocktakeStatus 一致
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
     * 备注
     */
    @TableField("remark")
    private String remark;
}
