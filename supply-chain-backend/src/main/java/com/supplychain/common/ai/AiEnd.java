package com.supplychain.common.ai;

import lombok.Getter;

/**
 * AI 调用的发起端，决定入站商业词的处理方式与 entrances 可见性
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Getter
public enum AiEnd {

    ADMIN("admin", "管理后台"),
    STORE("store", "门店端"),
    SUPPLIER("supplier", "供应商端");

    private final String code;
    private final String label;

    AiEnd(String code, String label) {
        this.code = code;
        this.label = label;
    }

    public static AiEnd of(String code) {
        for (AiEnd end : values()) {
            if (end.code.equals(code)) {
                return end;
            }
        }
        return ADMIN;
    }
}
