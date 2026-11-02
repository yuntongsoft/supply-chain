package com.supplychain.common.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 收货人类型枚举
 * 接收者类型：0-门店 1-供应商 2-管理员
 *
 * @author supply-chain
 * @since 2026-05-12
 */
@Getter
@AllArgsConstructor
public enum ReceiverTypeEnum {
    STORE("0", "门店"),
    SUPPLIER("1", "供应商"),
    ADMIN("2", "管理员");

    /** 接收者类型编码：0 门店、1 供应商、2 管理员 */
    private final String code;
    /** 接收者类型名称，用于消息接收方展示 */
    private final String name;

    /**
     * 按编码查找接收者类型，未匹配时返回 null
     *
     * @param code 接收者类型编码
     * @return 对应枚举，找不到则为 null
     */
    public static ReceiverTypeEnum getByCode(String code) {
        for (ReceiverTypeEnum item : ReceiverTypeEnum.values()) {
            if (item.getCode()==code){
                return item;
            }
        }
        return null;
    }
}
