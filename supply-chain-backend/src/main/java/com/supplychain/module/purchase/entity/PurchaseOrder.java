package com.supplychain.module.purchase.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 采购单实体类
 * 对应 purchase_order 表，平台择优下单后生成的正式采购单据
 *
 * @author supply-chain
 * @since 2026-06-26
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("purchase_order")
public class PurchaseOrder extends BaseEntity {

    /**
     * 采购单编号
     */
    @TableField("order_no")
    private String orderNo;

    /**
     * 询价单ID（关联inquiry_order）
     */
    @TableField("inquiry_id")
    private Long inquiryId;

    /**
     * 中标报价单ID（关联quote）
     */
    @TableField("quote_id")
    private Long quoteId;

    /**
     * 供应商ID（关联supplier）
     */
    @TableField("supplier_id")
    private Long supplierId;

    /**
     * 供应商名称
     */
    @TableField("supplier_name")
    private String supplierName;

    /**
     * 采购总金额
     */
    @TableField("total_amount")
    private BigDecimal totalAmount;

    /**
     * 采购单状态（数据字典：purchase_order_status）
     * 待配送、待配货、配货完成、已发货、门店待收货、已完结、履约异常、部分收货、部分异常
     * 人工新建的单据先落在待审核
     */
    @TableField("status")
    private String status;

    /**
     * 异常前履约阶段：首次上报异常时记录，异常全部解除后回到该阶段
     */
    @TableField("pre_abnormal_status")
    private String preAbnormalStatus;

    /**
     * 交货时间
     */
    @TableField("delivery_time")
    private LocalDateTime deliveryTime;

    /**
     * 配送要求
     */
    @TableField("delivery_requirement")
    private String deliveryRequirement;

    /**
     * 备注
     */
    @TableField("remark")
    private String remark;

    /**
     * 配送模式：0-直配 1-集采集配
     */
    @TableField("delivery_mode")
    private Integer deliveryMode;

    /**
     * 是否越库分拣：0-否 1-是
     */
    @TableField("cross_dock")
    private Integer crossDock;

    /**
     * 制单人：人工新建的采购单才写，自动定标生成的单为空
     */
    @TableField("operator_id")
    private Long operatorId;

    @TableField("operator_name")
    private String operatorName;

    /**
     * 审核人、审核时间与意见（驳回时必填）
     */
    @TableField("audit_id")
    private Long auditId;

    @TableField("audit_name")
    private String auditName;

    @TableField("audit_time")
    private LocalDateTime auditTime;

    @TableField("audit_remark")
    private String auditRemark;

    /**
     * 采购单明细列表（非数据库字段）
     */
    @TableField(exist = false)
    private List<PurchaseOrderItem> items;
}
