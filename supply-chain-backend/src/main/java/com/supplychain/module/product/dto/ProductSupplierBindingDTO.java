package com.supplychain.module.product.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 商品-供应商绑定 DTO
 * 包含供应商信息
 */
@Data
public class ProductSupplierBindingDTO {
    private Long id;
    private Long productId;
    private Long supplierId;
    private String supplierName;
    private String supplierCode;
    private String supplierType;
    private BigDecimal supplyPrice;
    private Integer supplyCycle;
    private String status;
    private String remark;
    private LocalDateTime createTime;
}
