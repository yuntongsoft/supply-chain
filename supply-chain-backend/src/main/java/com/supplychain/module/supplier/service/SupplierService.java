package com.supplychain.module.supplier.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.supplier.entity.Supplier;

/**
 * 供应商 Service 接口
 *
 * @author supply-chain
 * @since 2026-06-24
 */
public interface SupplierService {

    /**
     * 分页查询供应商
     */
    PageResult<Supplier> page(PageParam param, String keyword, String level, Integer status);

    /**
     * 根据ID获取供应商（含档案数据）
     */
    Supplier getById(Long id);

    /**
     * 新增供应商
     */
    void save(Supplier supplier);

    /**
     * 更新供应商
     */
    void update(Supplier supplier);

    /**
     * 入驻审核
     */
    void audit(Long id, String status);

    /**
     * 更新供应商状态
     */
    void updateStatus(Long id, String status);

    /**
     * 删除供应商（需先检查关联数据）
     */
    void delete(Long id);
}
