package com.supplychain.common.ai;

/**
 * 触发方式，落 ai_task_log.trigger_type。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
public enum AiTrigger {

    /** 业务页上现点现生成，同步等结果；定时与串联一律先写 status=0 行再异步投池 */
    CLICK(0),

    /** 定时批量（每日补货、批量识别） */
    SCHEDULED(1),

    /** 上游单据确认后串联投递 */
    CHAINED(2);

    private final int code;

    AiTrigger(int code) {
        this.code = code;
    }

    public int code() {
        return code;
    }
}
