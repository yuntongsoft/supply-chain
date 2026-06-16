package com.supplychain.common.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 收货人类型枚举
 * 接收者类型：0-门店 1-供应商 2-管理员
 */
@Getter
@AllArgsConstructor
public enum ReceiverTypeEnum {
    STORE("0", "门店"),
    SUPPLIER("1", "供应商"),
    ADMIN("2", "管理员");

    private final String code;
    private final String name;
    public static ReceiverTypeEnum getByCode(String code) {
        for (ReceiverTypeEnum item : ReceiverTypeEnum.values()) {
            if (item.getCode()==code){
                return item;
            }
        }
        return null;
    }
}
