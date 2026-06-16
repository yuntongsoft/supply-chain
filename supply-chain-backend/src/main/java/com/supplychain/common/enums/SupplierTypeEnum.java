package com.supplychain.common.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 供应商类型枚举
 * 0.主供应商 1.备选供应商
 */
@Getter
@AllArgsConstructor
public enum SupplierTypeEnum {
    MAIN_SUPPLIER("0", "主供应商"),
    BACKUP_SUPPLIER("1", "备选供应商");
    private final String code;
    private final String name;
    public static SupplierTypeEnum getByCode(String code) {
        for (SupplierTypeEnum item : SupplierTypeEnum.values()) {
            if (item.getCode()==code){
                return item;
            }
        }
        return null;
    }

}
