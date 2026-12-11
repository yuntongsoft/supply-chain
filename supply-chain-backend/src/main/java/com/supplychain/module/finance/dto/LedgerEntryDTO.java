package com.supplychain.module.finance.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 往来台账流水行，只读投影
 * 界面按 entryType 与 amount 的符号解释方向，本 DTO 不出「余额」这类需要上下文才成立的数
 *
 * @author supply-chain
 * @since 2026-12-10
 */
@Data
@Schema(description = "往来台账流水行")
public class LedgerEntryDTO {

    @Schema(description = "台账行ID")
    private Long id;

    @Schema(description = "供应商ID")
    private Long supplierId;

    @Schema(description = "供应商名称快照")
    private String supplierName;

    @Schema(description = "分录类型：1-下单承诺 2-收货应付 3-退供冲减 4-折让赔款 5-发票 6-付款 7-下单作废回滚 8-收货作废回滚 9-退供作废回滚 10-结算单作废回滚")
    private String entryType;

    @Schema(description = "带符号金额：增应付为正，冲减与反向行为负")
    private BigDecimal amount;

    @Schema(description = "业务日期，归期依据")
    private LocalDate bizDate;

    @Schema(description = "期间键 yyyyMM")
    private String periodKey;

    @Schema(description = "应付到期日，只有收货行有值")
    private LocalDate dueDate;

    @Schema(description = "采购单ID")
    private Long orderId;

    @Schema(description = "采购单明细ID")
    private Long orderItemId;

    @Schema(description = "商品ID")
    private Long productId;

    @Schema(description = "来源单据类型")
    private String sourceType;

    @Schema(description = "来源单据行ID")
    private Long sourceId;

    @Schema(description = "来源单据编号快照")
    private String sourceNo;

    @Schema(description = "被本行冲销的原台账行ID，正向行为空")
    private Long reverseOf;

    @Schema(description = "事件时间")
    private LocalDateTime eventTime;

    @Schema(description = "操作人名称")
    private String operatorName;

    @Schema(description = "备注")
    private String remark;
}
