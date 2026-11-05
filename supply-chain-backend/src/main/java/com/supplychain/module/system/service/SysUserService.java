package com.supplychain.module.system.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.system.dto.AdminLoginDTO;
import com.supplychain.module.system.dto.AdminUserDTO;
import com.supplychain.module.system.entity.SysUser;

/**
 * 系统用户 Service 接口
 *
 * @author supply-chain
 * @since 2026-06-05
 */
public interface SysUserService {

    /**
     * 分页查询系统用户
     */
    PageResult<AdminUserDTO> page(PageParam param, String keyword, String phone, Long roleId, Integer status);

    /**
     * 根据ID获取用户
     */
    AdminUserDTO getById(Long id);

    /**
     * 新增用户
     */
    void save(SysUser user);

    /**
     * 更新用户
     */
    void update(SysUser user);

    /**
     * 更新用户状态
     */
    void updateStatus(Long id, String status);

    /**
     * 将密码重置为随机密码
     *
     * @return 本次生成的明文密码，仅在当前响应中返回一次
     */
    String resetPassword(Long id);

    /**
     * 删除用户
     */
    void delete(Long id);

    /**
     * 登录
     */
    AdminLoginDTO login(String username, String password);

    /**
     * 获取当前用户信息
     */
    AdminUserDTO getCurrentUserInfo();

    /**
     * 修改密码
     * @param userId 用户ID
     * @param oldPassword 原密码
     * @param newPassword 新密码
     */
    void changePassword(Long userId, String oldPassword, String newPassword);
}
