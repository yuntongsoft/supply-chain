package com.supplychain.module.supplier.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.supplier.entity.SupplierAccount;

/**
 * 供应商账号 Service 接口
 *
 * @author supply-chain
 * @since 2026-06-22
 */
public interface SupplierAccountService {

    /**
     * 分页查询供应商账号
     */
    PageResult<SupplierAccount> page(PageParam param, Long supplierId);

    /**
     * 根据ID获取账号
     */
    SupplierAccount getById(Long id);

    /**
     * 新增供应商账号
     */
    void save(SupplierAccount account);

    /**
     * 更新供应商账号
     */
    void update(SupplierAccount account);

    /**
     * 更新账号状态
     */
    void updateStatus(Long id, String status);

    /**
     * 重置密码为随机密码
     *
     * @param id 账号 ID
     * @return 生成的明文密码，仅用于本次返回给管理员
     */
    String resetPassword(Long id);
}
