package com.supplychain.module.inquiry.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 询价单实体类
 * 对应 inquiry_order 表，记录向供应商发起的询价单信息
 *
 * @author supply-chain
 * @since 2026-06-05
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("inquiry_order")
public class InquiryOrder extends BaseEntity {

    /**
     * 询价单编号
     */
    @TableField("inquiry_no")
    private String inquiryNo;

    /**
     * 需求汇总ID（关联demand_aggregate）
     */
    @TableField("aggregate_id")
    private Long aggregateId;

    /**
     * 报价截止时间
     */
    @TableField("deadline")
    private LocalDateTime deadline;

    /**
     * 询价有效期（天）
     */
    @TableField("valid_days")
    private Integer validDays;

    /**
     * 供货要求
     */
    @TableField("supply_requirement")
    private String supplyRequirement;

    /**
     * 备注说明
     */
    @TableField("remark")
    private String remark;

    /**
     * 询价方式：0-自动询价 1-手动询价
     */
    @TableField("inquiry_mode")
    private String inquiryMode;

    /**
     * 询价状态（数据字典：INQUIRY_STATUS）
     * 0-待报价 1-已报价 2-评标中 3-已完成 4-已关闭 5-已过期
     */
    @TableField("status")
    private String status;

    /**
     * 失效时间（报价截止后自动失效）
     */
    @TableField("expire_time")
    private LocalDateTime expireTime;

}
