package com.supplychain.module.product.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 商品-供应商绑定 DTO
 * 包含供应商信息
 *
 * @author supply-chain
 * @since 2026-06-29
 */
@Data
public class ProductSupplierBindingDTO {
    /**
     * 绑定记录 ID
     */
    private Long id;
    /**
     * 商品 ID
     */
    private Long productId;
    /**
     * 供应商 ID
     */
    private Long supplierId;
    /**
     * 供应商名称
     */
    private String supplierName;
    /**
     * 供应商编码
     */
    private String supplierCode;
    /**
     * 供应商类型，如主供应商、备用供应商
     */
    private String supplierType;
    /**
     * 供货价（元）
     */
    private BigDecimal supplyPrice;
    /**
     * 供货周期（天）
     */
    private Integer supplyCycle;
    /**
     * 绑定状态
     */
    private String status;
    /**
     * 备注
     */
    private String remark;
    /**
     * 绑定创建时间
     */
    private LocalDateTime createTime;
}
