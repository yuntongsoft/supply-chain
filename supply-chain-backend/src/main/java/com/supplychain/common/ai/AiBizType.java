package com.supplychain.common.ai;

/**
 * ai_task_log.biz_type 的取值。连接键只用主键，业务对象类型必须与迁移脚本注释里的口径一致，
 * 否则失效回退按 biz_type+biz_id 找行会找不到。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
public final class AiBizType {

    public static final String INQUIRY_ORDER = "inquiry_order";

    public static final String PURCHASE_ORDER = "purchase_order";

    public static final String PURCHASE_REQUEST = "purchase_request";

    private AiBizType() {
    }
}
