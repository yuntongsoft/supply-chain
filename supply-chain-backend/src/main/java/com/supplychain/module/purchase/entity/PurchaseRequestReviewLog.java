package com.supplychain.module.purchase.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 要货单审核日志实体类
 * 对应 purchase_request_review_log 表，记录门店要货单的审核操作历史
 *
 * @author supply-chain
 * @since 2026-06-08
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("purchase_request_review_log")
public class PurchaseRequestReviewLog extends BaseEntity {

    /**
     * 要货单ID（关联purchase_request）
     */
    @TableField("request_id")
    private Long requestId;

    /**
     * 审核人ID
     */
    @TableField("reviewer_id")
    private Long reviewerId;

    /**
     * 审核人姓名
     */
    @TableField("reviewer_name")
    private String reviewerName;

    /**
     * 审核结果：0-通过 1-驳回
     */
    @TableField("review_result")
    private Integer reviewResult;

    /**
     * 驳回原因（审核通过时可为空）
     */
    @TableField("reject_reason")
    private String rejectReason;

    /**
     * 审核备注
     */
    @TableField("remark")
    private String remark;
}
