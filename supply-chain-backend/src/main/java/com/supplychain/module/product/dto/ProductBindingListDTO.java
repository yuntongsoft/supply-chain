package com.supplychain.module.product.dto;

import lombok.Data;

/**
 * 商品绑定列表 DTO
 *
 * @author supply-chain
 * @since 2026-07-02
 */
@Data
public class ProductBindingListDTO {
    /**
     * 商品 ID
     */
    private Long productId;
    /**
     * 商品编码
     */
    private String productCode;
    /**
     * 商品名称
     */
    private String productName;
    /**
     * 品牌
     */
    private String brand;
    /**
     * 规格型号
     */
    private String specification;
    /**
     * 所属分类名称，未匹配到时为 "-"
     */
    private String categoryName;
    /**
     * 已绑定的供应商数量
     */
    private Integer bindCount;
    /**
     * 主供应商名称，多个以顿号分隔，无绑定时为 "-"
     */
    private String mainSuppliers;
    /**
     * 备用供应商名称，多个以顿号分隔，无绑定时为 "-"
     */
    private String backupSuppliers;
}
