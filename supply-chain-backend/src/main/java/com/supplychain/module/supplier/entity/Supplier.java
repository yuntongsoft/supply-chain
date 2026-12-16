package com.supplychain.module.supplier.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 供应商实体类
 * 对应 supplier 表，管理供应商基本信息
 *
 * @author supply-chain
 * @since 2026-06-18
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("supplier")
public class Supplier extends BaseEntity {

    /**
     * 供应商编码
     */
    @TableField("supplier_code")
    private String supplierCode;

    /**
     * 供应商名称
     */
    @TableField("supplier_name")
    private String supplierName;

    /**
     * 供应商简称
     */
    @TableField("short_name")
    private String shortName;

    /**
     * 联系人
     */
    @TableField("contact_name")
    private String contactName;

    /**
     * 联系电话
     */
    @TableField("contact_phone")
    private String contactPhone;

    /**
     * 联系地址
     */
    @TableField("address")
    private String address;

    /**
     * 供应商等级
     */
    @TableField("level")
    private String level;

    /**
     * 状态：0-启用 1-禁用
     */
    @TableField("status")
    private String status;

    /**
     * 入驻审核状态：0-待审核 1-审核通过 2-审核驳回
     */
    @TableField("audit_status")
    private String auditStatus;

    /**
     * 入驻审核通过的时刻，待审核与驳回为空；报表的「新增入驻」按它归期
     */
    @TableField("audit_time")
    private LocalDateTime auditTime;

    /**
     * 报价次数
     */
    @TableField("quote_count")
    private Integer quoteCount;

    /**
     * 中标次数
     */
    @TableField("win_count")
    private Integer winCount;

    /**
     * 中标率
     */
    @TableField("win_rate")
    private BigDecimal winRate;

    /**
     * 履约评分
     */
    @TableField("performance_score")
    private BigDecimal performanceScore;

    /**
     * 结算账期（天），0 表示现结。收货分录的到期日 = 业务日期 + 该天数，
     * 写入时快照进 ledger_entry.due_date，之后改账期不回溯历史行
     */
    @TableField("payment_term_days")
    private Integer paymentTermDays;

    /**
     * 备注
     */
    @TableField("remark")
    private String remark;
}
