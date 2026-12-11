package com.supplychain.module.finance.dto;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 往来台账写入入参，LedgerSupport 的唯一载体
 * amount 为带符号金额，方向由 entryType 决定并在写入时校验
 *
 * @author supply-chain
 * @since 2026-12-10
 */
@Data
@Builder
public class LedgerMoveDTO {

    /**
     * 分录类型，取 StatusEnum.LedgerEntryType 编码，缺失时直接抛错
     */
    private String entryType;

    /**
     * 供应商ID，应付余额的分组键，缺失时直接抛错
     */
    private Long partyId;

    /**
     * 供应商名称快照
     */
    private String partyName;

    /**
     * 带符号金额：增应付为正、冲减为负；为空或 0 时本次写入直接跳过
     */
    private BigDecimal amount;

    /**
     * 业务日期，为空时按 eventTime 取日，两者都为空取当天
     */
    private LocalDate bizDate;

    /**
     * 应付到期日，只有收货分录会落库，其余类型写入时被丢弃
     */
    private LocalDate dueDate;

    /**
     * 采购单ID
     */
    private Long orderId;

    /**
     * 采购单明细ID，行级三单匹配的键
     */
    private Long orderItemId;

    /**
     * 商品ID
     */
    private Long productId;

    /**
     * 来源单据类型，参与幂等键，缺失时直接抛错
     */
    private String sourceType;

    /**
     * 来源单据行ID，参与幂等键，缺失时直接抛错
     */
    private Long sourceId;

    /**
     * 来源单据编号快照
     */
    private String sourceNo;

    /**
     * 事件时间，即审核/收货/出库/确认的实际时刻
     */
    private LocalDateTime eventTime;

    /**
     * 操作人ID
     */
    private Long operatorId;

    /**
     * 操作人名称
     */
    private String operatorName;

    /**
     * 备注
     */
    private String remark;
}
