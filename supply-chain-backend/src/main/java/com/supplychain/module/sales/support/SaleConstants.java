package com.supplychain.module.sales.support;

/**
 * 销售单据状态与来源常量，与 sale_order.status / source_type 一致
 * 销售是已发生的交易，登记即生效，不再走总部审核
 *
 * @author supply-chain
 * @since 2026-11-29
 */
public final class SaleConstants {

    /** 销售单/退货单状态：生效 */
    public static final String STATUS_EFFECTIVE = "0";

    /** 销售单/退货单状态：已作废 */
    public static final String STATUS_VOID = "1";

    /** 总部代登记 */
    public static final String SOURCE_MANUAL = "manual";

    /** 门店登记 */
    public static final String SOURCE_STORE = "store";

    /** 外部数据导入 */
    public static final String SOURCE_IMPORT = "import";

    /** 销售出库流水的来源单据类型 */
    public static final String LOG_SOURCE_ORDER = "sale_order";

    /** 销售退货入库流水的来源单据类型 */
    public static final String LOG_SOURCE_RETURN = "sale_return_order";

    /** 销售单号前缀 */
    public static final String SALE_NO_PREFIX = "SO";

    /** 退货单号前缀 */
    public static final String RETURN_NO_PREFIX = "SR";

    private SaleConstants() {
    }
}
