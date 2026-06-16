package com.supplychain.module.supplier.service;

import com.supplychain.module.supplier.dto.SupplierLoginDTO;
import com.supplychain.module.supplier.entity.Supplier;
import com.supplychain.module.supplier.vo.SupplierChangePasswordVO;
import com.supplychain.module.supplier.vo.SupplierLoginVO;

/**
 * 供应商认证 Service 接口
 * 处理供应商账号登录、登出、获取信息、修改密码等认证相关业务逻辑
 *
 * @author supply-chain
 * @since 2026-06-02
 */
public interface SupplierAuthService {

    /**
     * 供应商账号登录
     *
     * @param vo 登录请求，包含 username 和 password
     * @return 登录结果，包含 token、账号信息、供应商信息
     */
    SupplierLoginDTO login(SupplierLoginVO vo);

    /**
     * 供应商账号登出
     */
    void logout();

    /**
     * 获取当前登录的供应商信息
     *
     * @return 供应商详细信息
     */
    Supplier getCurrentSupplier();

    /**
     * 修改密码
     *
     * @param vo 修改密码参数，包含旧密码、新密码、确认密码
     */
    void changePassword(SupplierChangePasswordVO vo);
}
