package com.supplychain.common.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 供应商类型枚举
 * 0.主供应商 1.备选供应商
 *
 * @author supply-chain
 * @since 2026-05-11
 */
@Getter
@AllArgsConstructor
public enum SupplierTypeEnum {
    MAIN_SUPPLIER("0", "主供应商"),
    BACKUP_SUPPLIER("1", "备选供应商");
    /** 供应商类型编码：0 主供应商、1 备选供应商 */
    private final String code;
    /** 供应商类型名称，用于供应商列表展示 */
    private final String name;

    /**
     * 按编码查找供应商类型，未匹配时返回 null
     *
     * @param code 供应商类型编码
     * @return 对应枚举，找不到则为 null
     */
    public static SupplierTypeEnum getByCode(String code) {
        for (SupplierTypeEnum item : SupplierTypeEnum.values()) {
            if (item.getCode()==code){
                return item;
            }
        }
        return null;
    }

}
