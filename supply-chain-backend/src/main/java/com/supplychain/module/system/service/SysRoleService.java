package com.supplychain.module.system.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.system.entity.SysRole;

import java.util.List;

/**
 * 系统角色 Service 接口
 *
 * @author supply-chain
 * @since 2026-06-05
 */
public interface SysRoleService {

    /**
     * 分页查询角色列表
     */
    PageResult<SysRole> page(PageParam param, String keyword,String status);

    /**
     * 查询所有角色
     */
    List<SysRole> listAll();

    /**
     * 根据ID获取角色
     */
    SysRole getById(Long id);

    /**
     * 新增角色
     */
    void save(SysRole role);

    /**
     * 更新角色
     */
    void update(SysRole role);

    /**
     * 删除角色
     */
    void delete(Long id);

    /**
     * 启用/禁用角色
     */
    void toggleStatus(Long id);

    /**
     * 分配权限
     */
    void assignPermissions(Long roleId, List<Long> permissionIds);

    /**
     * 查询角色已分配的菜单ID列表
     */
    List<Long> getAssignedMenuIds(Long roleId);
}
