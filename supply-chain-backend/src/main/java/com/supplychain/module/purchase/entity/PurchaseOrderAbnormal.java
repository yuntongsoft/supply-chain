package com.supplychain.module.purchase.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 采购单异常记录实体类
 * 对应 purchase_order_abnormal 表，记录履约过程中的异常情况
 *
 * @author supply-chain
 * @since 2026-06-05
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("purchase_order_abnormal")
public class PurchaseOrderAbnormal extends BaseEntity {

    /**
     * 采购单ID（关联purchase_order）
     */
    @TableField("order_id")
    private Long orderId;

    /**
     * 门店ID（关联store，可为空）
     * - 门店上报异常时有值
     * - 管理员/系统主动标记异常时为空（表示整单异常）
     */
    @TableField("store_id")
    private Long storeId;

    /**
     * 异常类型（数据字典：ABNORMAL_TYPE）
     * 逾期未配货、缺货、发货延迟等
     */
    @TableField("abnormal_type")
    private String abnormalType;

    /**
     * 异常描述
     */
    @TableField("description")
    private String description;

    /**
     * 处理方式：0-线上沟通 1-终止重采 2-其他
     */
    @TableField("handle_method")
    private String handleMethod;

    /**
     * 处理结果
     */
    @TableField("handle_result")
    private String handleResult;

    /**
     * 异常状态：0-待处理 1-处理中 2-已解决 3-已关闭 4-已升级
     */
    @TableField("abnormal_status")
    private String abnormalStatus;

    /**
     * 证据图片(JSON数组)
     */
    @TableField("evidence_images")
    private String evidenceImages;

    /**
     * 证据文件(JSON数组)
     */
    @TableField("evidence_files")
    private String evidenceFiles;

    /**
     * 供应商回复
     */
    @TableField("supplier_response")
    private String supplierResponse;

    /**
     * 供应商回复时间
     */
    @TableField("supplier_response_time")
    private LocalDateTime supplierResponseTime;

    /**
     * 管理员备注
     */
    @TableField("admin_remark")
    private String adminRemark;

    /**
     * 管理员处理时间
     */
    @TableField("admin_handle_time")
    private LocalDateTime adminHandleTime;

    /**
     * 退款金额
     */
    @TableField("refund_amount")
    private BigDecimal refundAmount;

    /**
     * 赔偿金额
     */
    @TableField("compensation_amount")
    private BigDecimal compensationAmount;

    /**
     * 解决时间
     */
    @TableField("resolve_time")
    private LocalDateTime resolveTime;

    /**
     * 解决方式
     */
    @TableField("resolve_method")
    private String resolveMethod;

    /**
     * 升级次数
     */
    @TableField("escalation_count")
    private Integer escalationCount;

    /**
     * 最后升级时间
     */
    @TableField("last_escalation_time")
    private LocalDateTime lastEscalationTime;

    /**
     * 操作人ID
     */
    @TableField("operator_id")
    private Long operatorId;

    /**
     * 操作人姓名
     */
    @TableField("operator_name")
    private String operatorName;
}
