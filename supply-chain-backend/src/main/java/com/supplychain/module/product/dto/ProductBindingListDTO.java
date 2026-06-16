package com.supplychain.module.product.dto;

import lombok.Data;

/**
 * 商品绑定列表 DTO
 */
@Data
public class ProductBindingListDTO {
    private Long productId;
    private String productCode;
    private String productName;
    private String brand;
    private String specification;
    private String categoryName;
    private Integer bindCount;
    private String mainSuppliers;
    private String backupSuppliers;
}
