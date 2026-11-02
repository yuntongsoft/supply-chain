package com.supplychain.module.supplier.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.supplier.dto.SupplierBoundProductDTO;
import com.supplychain.module.supplier.dto.SupplierOrderRecordDTO;
import com.supplychain.module.supplier.dto.SupplierQuoteRecordDTO;
import com.supplychain.module.supplier.dto.SupplierStatisticsDTO;
import com.supplychain.module.supplier.entity.Supplier;

import java.util.List;

/**
 * 供应商管理 Service 接口
 *
 * @author supply-chain
 * @since 2026-06-17
 */
public interface SupplierManagementService {

    /**
     * 根据商品获取供应商列表
     */
    List<Supplier> getSuppliersByProducts(String productIds);

    /**
     * 切换供应商状态
     */
    void toggleStatus(Long id, String status);

    /**
     * 获取供应商绑定的商品列表
     */
    List<SupplierBoundProductDTO> getBoundProducts(Long supplierId);

    /**
     * 获取供应商绑定的商品列表（分页）
     */
    PageResult<SupplierBoundProductDTO> getBoundProductsPaged(Long supplierId, PageParam param);

    /**
     * 获取供应商统计数据
     */
    SupplierStatisticsDTO getStatistics(Long supplierId);

    /**
     * 获取供应商报价记录（分页）
     */
    PageResult<SupplierQuoteRecordDTO> getQuoteRecords(Long supplierId, PageParam param);

    /**
     * 获取供应商业务订单记录（分页）
     */
    PageResult<SupplierOrderRecordDTO> getOrderRecords(Long supplierId, PageParam param);

    /**
     * 重新计算供应商业务统计指标
     * 包括：quote_count（报价次数）、win_count（中标次数）、win_rate（中标率）、performance_score（履约评分，最大5分）
     *
     * @param supplierId 供应商ID
     */
    void recalculateSupplierStats(Long supplierId);
}
