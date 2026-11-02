package com.supplychain.module.supplier.dto;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 供应商绑定商品 DTO
 *
 * @author supply-chain
 * @since 2026-06-12
 */
@Data
public class SupplierBoundProductDTO {
    /** 商品供应商绑定关系 ID */
    private Long id;
    /** 商品 ID，关联 product 表 */
    private Long productId;
    /** 商品名称 */
    private String productName;
    /** 商品编码 */
    private String productCode;
    /** 商品规格 */
    private String specification;
    /** 计量单位 */
    private String unit;
    /** 供应商类型：0-主供，1-备选 */
    private String supplierType;
    /** 供货价（元） */
    private BigDecimal supplyPrice;
    /** 供货周期（天） */
    private Integer supplyCycle;
    /** 绑定状态：0-启用，1-禁用 */
    private String status;
}
