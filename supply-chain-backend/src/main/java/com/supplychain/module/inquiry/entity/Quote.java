package com.supplychain.module.inquiry.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 报价单实体类
 * 对应 quote 表，供应商对询价单的报价记录
 *
 * @author supply-chain
 * @since 2026-06-18
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("quote")
public class Quote extends BaseEntity {

    /**
     * 询价单ID（关联inquiry_order）
     */
    @TableField("inquiry_id")
    private Long inquiryId;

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
     * 报价总金额
     */
    @TableField("total_amount")
    private BigDecimal totalAmount;

    /**
     * 供货周期
     */
    @TableField("supply_cycle")
    private String supplyCycle;


    /**
     * 配送方式
     */
    @TableField("delivery_mode")
    private String deliveryMode;

    /**
     * 售后说明
     */
    @TableField("after_sale_desc")
    private String afterSaleDesc;

    /**
     * 报价单状态（供应商维度）：0-待报价 1-已报价 2-平台比价中 3-已完成 4-已关闭 5-已过期
     * 注意：具体的中标/未中标状态由 quote_item.status（商品级别）管理
     */
    @TableField("status")
    private String status;

    /**
     * 报价提交时间（供应商完成报价并提交的时间）
     * 区别于 createTime（记录创建时间），此字段记录实际提交报价的时刻
     */
    @TableField("quote_submit_time")
    private LocalDateTime quoteSubmitTime;

    /**
     * 供应商历史履约评分（非数据库字段，从 supplier 表关联查询）
     */
    @TableField(exist = false)
    private BigDecimal performanceScore;

}
