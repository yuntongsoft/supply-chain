package com.supplychain.module.wms.support;

/**
 * 仓储单据来源，写入 source_type 列
 * 门店发起的单据才向门店推送审核结果，也允许门店自行撤回
 *
 * @author supply-chain
 * @since 2026-11-23
 */
public final class WmsSourceType {

    /** 总部代登记 */
    public static final String MANUAL = "manual";

    /** 门店发起 */
    public static final String STORE_SUBMIT = "store_submit";

    private WmsSourceType() {
    }
}
