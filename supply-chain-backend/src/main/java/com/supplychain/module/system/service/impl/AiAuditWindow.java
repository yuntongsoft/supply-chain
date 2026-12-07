package com.supplychain.module.system.service.impl;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

/**
 * AI 审计视图的时间窗归一：调用记录页与采纳效果页共用，避免一个查窗一个查全表。
 * 账本表按月增长，无界区间会让计数跟着保留期一起变慢，两个入口各算各的还会让同一天的两份数字对不上。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
final class AiAuditWindow {

    /** 空窗口的兜底跨度：这两个页面都是明细排查视图，不是跨年统计 */
    static final int DEFAULT_LOOKBACK_DAYS = 7;

    /** 显式区间的跨度上限：账本按 ai.log-retention-days 保留，更长的区间交给指标口径 */
    static final int MAX_RANGE_DAYS = 90;

    private AiAuditWindow() {
    }

    /**
     * @return 兜底说明；用户所选区间原样生效时返回 null，页面据此回一句看到是哪一段
     */
    static Resolved resolve(LocalDateTime start, LocalDateTime end) {
        LocalDateTime to = end == null ? LocalDateTime.now() : end;
        if (start == null) {
            return new Resolved(to.minusDays(DEFAULT_LOOKBACK_DAYS), to,
                    "未选开始时间，已按结束时间前 " + DEFAULT_LOOKBACK_DAYS + " 天统计");
        }
        if (!start.isBefore(to)) {
            return new Resolved(to.minusDays(DEFAULT_LOOKBACK_DAYS), to,
                    "开始时间不早于结束时间，已改按最近 " + DEFAULT_LOOKBACK_DAYS + " 天统计");
        }
        if (ChronoUnit.DAYS.between(start, to) > MAX_RANGE_DAYS) {
            return new Resolved(to.minusDays(MAX_RANGE_DAYS), to,
                    "所选跨度超过 " + MAX_RANGE_DAYS + " 天，起点已收敛到结束时间前 " + MAX_RANGE_DAYS + " 天");
        }
        return new Resolved(start, to, null);
    }

    record Resolved(LocalDateTime start, LocalDateTime end, String note) {
    }
}
