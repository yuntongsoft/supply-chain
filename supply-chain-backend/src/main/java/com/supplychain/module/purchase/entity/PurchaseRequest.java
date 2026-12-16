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
 * 要货单实体类
 * 对应 purchase_request 表，门店发起的要货需求单
 *
 * @author supply-chain
 * @since 2026-07-01
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("purchase_request")
public class PurchaseRequest extends BaseEntity {

    /**
     * 要货单编号
     */
    @TableField("request_no")
    private String requestNo;

    /**
     * 门店ID（关联store）
     */
    @TableField("store_id")
    private Long storeId;

    /**
     * 门店名称
     */
    @TableField("store_name")
    private String storeName;

    /**
     * 期望到货时间
     */
    @TableField("expected_arrival_time")
    private LocalDateTime expectedArrivalTime;

    /**
     * 紧急程度（数据字典：URGENT_LEVEL）
     */
    @TableField("urgent_level")
    private String urgentLevel;

    /**
     * 备注说明
     */
    @TableField("remark")
    private String remark;

    /**
     * 单据状态（数据字典：REQUEST_STATUS）
     * 0-待审核 1-审核通过 2-审核驳回
     */
    @TableField("status")
    private String status;

    /**
     * 门店提交要货的时刻，期间归集依据；补录进来的单据以它而不是建档日归期
     */
    @TableField("submit_time")
    private LocalDateTime submitTime;

    /**
     * 门店查看驳回原因的时间，为空表示驳回提醒未读
     */
    @TableField("reject_ack_time")
    private LocalDateTime rejectAckTime;

    /**
     * 是否已汇总（0-未汇总，1-已汇总）
     */
    @TableField("aggregated")
    private String aggregated;

    /**
     * 要货单明细列表（非数据库字段）
     */
    @TableField(exist = false)
    private List<PurchaseRequestItem> items;

    /**
     * 商品项数（非数据库字段）
     */
    @TableField(exist = false)
    private Integer itemCount;

    /**
     * 商品汇总描述（非数据库字段）
     */
    @TableField(exist = false)
    private String goodsSummary;

    /**
     * 状态标签（非数据库字段）
     */
    @TableField(exist = false)
    private String statusLabel;

    /**
     * 涉及供应商数量（非数据库字段）
     */
    @TableField(exist = false)
    private Integer supplierCount;

    /**
     * 预估总价（非数据库字段）
     */
    @TableField(exist = false)
    private BigDecimal estimatedTotalPrice;
}
