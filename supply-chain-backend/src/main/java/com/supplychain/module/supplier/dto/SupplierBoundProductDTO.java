package com.supplychain.module.supplier.dto;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 供应商绑定商品 DTO
 */
@Data
public class SupplierBoundProductDTO {
    private Long id;
    private Long productId;
    private String productName;
    private String productCode;
    private String specification;
    private String unit;
    private String supplierType;
    private BigDecimal supplyPrice;
    private Integer supplyCycle;
    private String status;
}
