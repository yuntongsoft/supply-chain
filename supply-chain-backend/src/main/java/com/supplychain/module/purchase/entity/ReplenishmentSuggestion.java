package com.supplychain.module.purchase.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 补货建议实体，对应 replenishment_suggestion 表。
 * 采纳与忽略的状态只记在这张表；ai_task_id 是批量生成那一行日志的显式引用。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("replenishment_suggestion")
public class ReplenishmentSuggestion extends BaseEntity {

    /** 0-数据不足 1-待处理 2-已采纳 3-已忽略 */
    public static final int STATUS_INSUFFICIENT = 0;
    public static final int STATUS_PENDING = 1;
    public static final int STATUS_ADOPTED = 2;
    public static final int STATUS_IGNORED = 3;

    @TableField("as_of_date")
    private LocalDate asOfDate;

    @TableField("store_id")
    private Long storeId;

    @TableField("product_id")
    private Long productId;

    @TableField("avg_daily_qty")
    private BigDecimal avgDailyQty;

    @TableField("daily_stddev")
    private BigDecimal dailyStddev;

    @TableField("lead_days")
    private Integer leadDays;

    @TableField("available_qty")
    private BigDecimal availableQty;

    @TableField("pending_recv_qty")
    private BigDecimal pendingRecvQty;

    @TableField("received_qty")
    private BigDecimal receivedQty;

    @TableField("damaged_qty")
    private BigDecimal damagedQty;

    @TableField("safety_qty")
    private BigDecimal safetyQty;

    @TableField("suggested_qty")
    private BigDecimal suggestedQty;

    @TableField("status")
    private Integer status;

    /** 忽略动作发生时间，仅忽略时写入 */
    @TableField("ignore_time")
    private LocalDateTime ignoreTime;

    /** 忽略冷却到期日，判定只看这一列 */
    @TableField("ignored_until")
    private LocalDate ignoredUntil;

    /** 模型依据，仅管理端下发 */
    @TableField("reason")
    private String reason;

    @TableField("request_id")
    private Long requestId;

    @TableField("ai_task_id")
    private Long aiTaskId;
}
