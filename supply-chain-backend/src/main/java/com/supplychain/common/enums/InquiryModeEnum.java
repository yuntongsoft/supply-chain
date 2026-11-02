package com.supplychain.common.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;
/**
 * 询价方式枚举
 * 0.自动询价 1.手动询价 2.直接询价
 *
 * @author supply-chain
 * @since 2026-05-26
 */
@Getter
@AllArgsConstructor
public enum InquiryModeEnum {
    AUTO("0", "自动询价"),
    MANUAL("1", "手动询价"),
    DIRECT("2", "直接询价");
    /** 询价方式编码：0 自动、1 手动、2 直接 */
    private final String code;
    /** 询价方式名称，用于前端展示 */
    private final String name;

    /**
     * 按编码查找询价方式，未匹配时返回 null
     *
     * @param code 询价方式编码
     * @return 对应枚举，找不到则为 null
     */
    public static InquiryModeEnum getByCode(String code) {
        for (InquiryModeEnum item : InquiryModeEnum.values()) {
            if (item.getCode()==code){
                return item;
            }
        }
        return null;
    }
}
