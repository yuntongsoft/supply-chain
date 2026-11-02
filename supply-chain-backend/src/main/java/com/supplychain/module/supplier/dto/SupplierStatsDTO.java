package com.supplychain.module.supplier.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 供应商统计数据 DTO
 *
 * @author supply-chain
 * @since 2026-06-19
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SupplierStatsDTO {
    
    /**
     * 待报价数量
     */
    private Long pendingCount;
    
    /**
     * 已报价数量
     */
    private Long quotedCount;
    
    /**
     * 已中标数量
     */
    private Long wonCount;
}
