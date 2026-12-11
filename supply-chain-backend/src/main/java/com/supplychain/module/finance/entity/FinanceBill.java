package com.supplychain.module.finance.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 结算单实体类，对应 finance_bill 表
 * 发票与付款共用一表由 billType 分流，审核、作废与附件链只实现一遍
 *
 * @author supply-chain
 * @since 2026-12-10
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("finance_bill")
public class FinanceBill extends BaseEntity {

    /**
     * 结算单号，服务端按类型前缀生成
     */
    @TableField("bill_no")
    private String billNo;

    /**
     * 结算类型，取 StatusEnum.FinanceBillType 编码
     */
    @TableField("bill_type")
    private String billType;

    /**
     * 供应商ID
     */
    @TableField("supplier_id")
    private Long supplierId;

    /**
     * 供应商名称快照
     */
    @TableField("supplier_name")
    private String supplierName;

    /**
     * 票据日期：开票日或付款日，确认后作为台账行的业务日期
     */
    @TableField("bill_date")
    private LocalDate billDate;

    /**
     * 发票号码，付款单为空；不拆税额，登记含税口径
     */
    @TableField("invoice_no")
    private String invoiceNo;

    /**
     * 价税合计或实付金额，由明细行求和写入，不接受前端直填
     */
    @TableField("amount")
    private BigDecimal amount;

    /**
     * 状态，取 StatusEnum.FinanceBillStatus 编码；只有已确认进台账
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
     * 审核时间，即台账行的事件时间
     */
    @TableField("audit_time")
    private LocalDateTime auditTime;

    /**
     * 审核意见，驳回时必填
     */
    @TableField("audit_remark")
    private String auditRemark;

    /**
     * 作废时间
     */
    @TableField("void_time")
    private LocalDateTime voidTime;

    /**
     * 附件文件ID的 JSON 数组，指向 file_upload_info
     */
    @TableField("attachment_file_ids")
    private String attachmentFileIds;

    /**
     * 备注
     */
    @TableField("remark")
    private String remark;
}
