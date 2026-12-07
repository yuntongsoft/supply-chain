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

    /** 补货建议按门店成批生成，biz_id 存门店 ID：一次生成对一家门店只落一行任务日志 */
    public static final String STORE_REPLENISHMENT = "store_replenishment";

    /** 销售导入的表头映射针对整个文件而不是某张单据，只写 biz_type，biz_id 为空 */
    public static final String SALES_IMPORT = "sales_import";

    /** 异常草稿挂在异常工单上而不是采购单上：一张单可能有多条异常，按单据回查会把别的工单的建议捡回来 */
    public static final String PURCHASE_ABNORMAL = "purchase_order_abnormal";

    /** 报表问答不针对任何单据，只留 biz_type：一次提问对应一张报表的取数，没有单据主键可挂 */
    public static final String REPORT = "report";

    private AiBizType() {
    }
}
