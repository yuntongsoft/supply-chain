package com.supplychain.module.finance.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 结算单
 *
 * @author supply-chain
 * @since 2026-12-10
 */
@Data
@Schema(description = "结算单")
public class FinanceBillDTO {

    @Schema(description = "结算单ID")
    private Long id;

    @Schema(description = "结算单号：发票 FB、付款 PA 前缀")
    private String billNo;

    @Schema(description = "结算类型：1-发票登记 2-付款登记")
    private String billType;

    @Schema(description = "供应商ID")
    private Long supplierId;

    @Schema(description = "供应商名称快照")
    private String supplierName;

    @Schema(description = "票据日期，即台账行的业务日期")
    private LocalDate billDate;

    @Schema(description = "发票号码，付款单为空")
    private String invoiceNo;

    @Schema(description = "价税合计或实付金额，等于明细行合计")
    private BigDecimal amount;

    @Schema(description = "状态：0-待审核 1-已确认 2-已驳回 3-已作废，仅已确认进台账")
    private String status;

    @Schema(description = "发起人名称")
    private String operatorName;

    @Schema(description = "审核人名称")
    private String auditName;

    @Schema(description = "审核时间，即台账行的事件时间")
    private LocalDateTime auditTime;

    @Schema(description = "审核意见，驳回时必填")
    private String auditRemark;

    @Schema(description = "作废时间")
    private LocalDateTime voidTime;

    @Schema(description = "登记时间，界面在票据日期之前兜底展示")
    private LocalDateTime createTime;

    @Schema(description = "附件文件ID的JSON数组字符串")
    private String attachmentFileIds;

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "结算明细，仅详情接口返回")
    private List<FinanceBillItemDTO> items;
}
