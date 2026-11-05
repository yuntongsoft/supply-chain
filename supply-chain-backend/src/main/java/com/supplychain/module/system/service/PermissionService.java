package com.supplychain.module.system.service;

import com.supplychain.module.system.entity.SysRole;

import java.util.Collection;
import java.util.List;

/**
 * 后台账号权限查询服务
 * 统一提供角色编码与权限标识，供 Sa-Token 鉴权与前端按钮权限共用
 *
 * @author supply-chain
 * @since 2026-11-05
 */
public interface PermissionService {

    List<String> getRoleCodes(Long userId);

    List<String> getPermissionCodes(Long userId);

    /** 补齐所有上级菜单ID，避免只分配子节点时菜单树缺父级 */
    List<Long> expandWithAncestors(Collection<Long> menuIds);

    /** 用户或角色未启用时返回 null */
    SysRole getEnabledRole(Long userId);
}
