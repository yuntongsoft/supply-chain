package com.supplychain.common.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;
/**
 * 推送渠道枚举
 * 推送渠道: 0-站内 1-小程序模板 2-全部
 */
@Getter
@AllArgsConstructor
public enum PushChannelEnum {

    INTERNAL("0", "站内"),
    MINI_PROGRAM("1", "小程序模板"),
    ALL("2", "全部");

    private final String code;
    private final String name;
    public static PushChannelEnum getByCode(String code) {
        for (PushChannelEnum item : PushChannelEnum.values()) {
            if (item.getCode()==code){
                return item;
            }
        }
        return null;
    }
}
