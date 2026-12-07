package com.supplychain.module.purchase.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 管理端补货建议行。与门店端出参不同，这里带模型依据与关联要货单状态：
 * 管理员要能回答「这条为什么被忽略」「采纳后又撤回的单还挂着吗」。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Data
public class ReplenishmentSuggestionAdminDTO {

    private Long id;

    private LocalDate asOfDate;

    private Long storeId;

    private String storeName;

    private Long productId;

    private String productCode;

    private String productName;

    private String specification;

    private String unit;

    private BigDecimal avgDailyQty;

    private BigDecimal dailyStddev;

    private Integer leadDays;

    private BigDecimal availableQty;

    private BigDecimal pendingRecvQty;

    private BigDecimal receivedQty;

    private BigDecimal damagedQty;

    private BigDecimal safetyQty;

    private BigDecimal suggestedQty;

    /** 0-数据不足 1-待处理 2-已采纳 3-已忽略 */
    private Integer status;

    /** 数据不足时缺的是哪一项，其他状态为空 */
    private String statusHint;

    private LocalDateTime ignoreTime;

    private LocalDate ignoredUntil;

    /** 模型依据，仅管理端下发 */
    private String reason;

    private Long requestId;

    /** 采纳后生成的要货单号 */
    private String requestNo;

    /** 要货单当前状态；撤回/驳回时页面据此把这条采纳标为已失效 */
    private String requestStatus;
}
