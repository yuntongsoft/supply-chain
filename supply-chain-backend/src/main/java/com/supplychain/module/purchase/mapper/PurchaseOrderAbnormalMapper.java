package com.supplychain.module.purchase.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.module.purchase.entity.PurchaseOrderAbnormal;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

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

    /**
     * 按异常状态分组统计数量
     */
    @Select("SELECT abnormal_status AS abnormalStatus, COUNT(*) AS total "
            + "FROM purchase_order_abnormal WHERE deleted = 0 GROUP BY abnormal_status")
    java.util.List<java.util.Map<String, Object>> countGroupByStatus();

    /**
     * 统计指定时间之后新增的异常数量
     */
    @Select("SELECT COUNT(*) FROM purchase_order_abnormal WHERE deleted = 0 AND create_time >= #{start}")
    long countCreatedSince(@Param("start") java.time.LocalDateTime start);
}
