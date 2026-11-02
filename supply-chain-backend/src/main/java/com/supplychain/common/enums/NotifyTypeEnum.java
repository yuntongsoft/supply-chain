package com.supplychain.common.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;
/**
 * 通知类型枚举
 * 业务通知:系统通知 warning:预警提醒 system:系统消息
 *
 * @author supply-chain
 * @since 2026-05-19
 */
@Getter
@AllArgsConstructor
public enum NotifyTypeEnum {
    BUSINESS("business", "业务通知"),
    WARNING("warning", "预警提醒"),
    SYSTEM("system", "系统消息");
    /** 通知类型编码：business 业务通知、warning 预警提醒、system 系统消息 */
    private final String code;
    /** 通知类型名称，用于消息列表分类展示 */
    private final String name;

    /**
     * 按编码查找通知类型，未匹配时返回 null
     *
     * @param code 通知类型编码
     * @return 对应枚举，找不到则为 null
     */
    public static NotifyTypeEnum getByCode(String code) {
        for (NotifyTypeEnum item : NotifyTypeEnum.values()) {
            if (item.getCode()==code){
                return item;
            }
        }
        return null;
    }

}
