package com.supplychain.common.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;
/**
 * 通知类型枚举
 * 业务通知:系统通知 warning:预警提醒 system:系统消息
 */
@Getter
@AllArgsConstructor
public enum NotifyTypeEnum {
    BUSINESS("business", "业务通知"),
    WARNING("warning", "预警提醒"),
    SYSTEM("system", "系统消息");
    private final String code;
    private final String name;
    public static NotifyTypeEnum getByCode(String code) {
        for (NotifyTypeEnum item : NotifyTypeEnum.values()) {
            if (item.getCode()==code){
                return item;
            }
        }
        return null;
    }

}
