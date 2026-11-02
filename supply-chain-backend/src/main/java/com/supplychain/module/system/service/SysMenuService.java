package com.supplychain.module.system.service;

import com.supplychain.module.system.entity.SysMenu;

import java.util.List;

/**
 * 系统菜单 Service 接口
 *
 * @author supply-chain
 * @since 2026-06-04
 */
public interface SysMenuService {

    /**
     * 查询菜单树
     */
    List<SysMenu> getMenuTree();

    /**
     * 根据ID获取菜单
     */
    SysMenu getById(Long id);

    /**
     * 新增菜单
     */
    void save(SysMenu menu);

    /**
     * 更新菜单
     */
    void update(SysMenu menu);

    /**
     * 删除菜单
     */
    void delete(Long id);

    /**
     * 切换菜单状态
     */
    void toggleStatus(Long id);

    /**
     * 获取当前用户的菜单树
     */
    List<SysMenu> getUserMenuTree();

    /**
     * 获取当前用户的权限列表
     */
    List<String> getUserPermissions();
}
