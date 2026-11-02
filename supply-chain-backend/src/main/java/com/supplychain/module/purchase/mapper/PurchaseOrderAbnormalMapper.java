package com.supplychain.module.purchase.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.module.purchase.entity.PurchaseOrderAbnormal;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 采购单异常 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-06-11
 */
@Mapper
public interface PurchaseOrderAbnormalMapper extends BaseMapper<PurchaseOrderAbnormal> {

    /**
     * 管理员分页查询异常列表（防SQL注入）
     */
    Page<PurchaseOrderAbnormal> pageWithKeyword(
            Page<PurchaseOrderAbnormal> page,
            @Param("abnormalStatus") Integer abnormalStatus,
            @Param("keyword") String keyword
    );

    /**
     * 供应商分页查询异常列表（防SQL注入）
     */
    Page<PurchaseOrderAbnormal> pageBySupplierWithKeyword(
            Page<PurchaseOrderAbnormal> page,
            @Param("supplierId") Long supplierId,
            @Param("abnormalStatus") Integer abnormalStatus,
            @Param("keyword") String keyword
    );

    /**
     * 门店分页查询异常列表（防SQL注入）
     */
    Page<PurchaseOrderAbnormal> pageByStore(
            Page<PurchaseOrderAbnormal> page,
            @Param("storeId") Long storeId,
            @Param("abnormalStatus") Integer abnormalStatus
    );

    /**
     * 统计供应商异常数量（防SQL注入）
     */
    java.util.List<PurchaseOrderAbnormal> countBySupplierId(@Param("supplierId") Long supplierId);

    /**
     * 统计门店异常数量（防SQL注入）
     */
    java.util.List<PurchaseOrderAbnormal> countByStoreId(@Param("storeId") Long storeId);
}
