package com.supplychain.common.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;
/**
 * 询价方式枚举
 * 0.自动询价 1.手动询价 2.直接询价
 */
@Getter
@AllArgsConstructor
public enum InquiryModeEnum {
    AUTO("0", "自动询价"),
    MANUAL("1", "手动询价"),
    DIRECT("2", "直接询价");
    private final String code;
    private final String name;
    public static InquiryModeEnum getByCode(String code) {
        for (InquiryModeEnum item : InquiryModeEnum.values()) {
            if (item.getCode()==code){
                return item;
            }
        }
        return null;
    }
}
