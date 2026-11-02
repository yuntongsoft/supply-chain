package com.supplychain.common.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;
/**
 * 推送渠道枚举
 * 推送渠道: 0-站内 1-小程序模板 2-全部
 *
 * @author supply-chain
 * @since 2026-05-15
 */
@Getter
@AllArgsConstructor
public enum PushChannelEnum {

    INTERNAL("0", "站内"),
    MINI_PROGRAM("1", "小程序模板"),
    ALL("2", "全部");

    /** 推送渠道编码：0 站内、1 小程序模板、2 全部 */
    private final String code;
    /** 推送渠道名称，用于通知配置页面展示 */
    private final String name;

    /**
     * 按编码查找推送渠道，未匹配时返回 null
     *
     * @param code 推送渠道编码
     * @return 对应枚举，找不到则为 null
     */
    public static PushChannelEnum getByCode(String code) {
        for (PushChannelEnum item : PushChannelEnum.values()) {
            if (item.getCode()==code){
                return item;
            }
        }
        return null;
    }
}
