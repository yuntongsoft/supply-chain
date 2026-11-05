package com.supplychain.module.system.service.impl;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.system.entity.SysMenu;
import com.supplychain.module.system.entity.SysRole;
import com.supplychain.module.system.entity.SysUser;
import com.supplychain.module.system.mapper.SysMenuMapper;
import com.supplychain.module.system.mapper.SysRoleMapper;
import com.supplychain.module.system.mapper.SysRoleMenuMapper;
import com.supplychain.module.system.mapper.SysUserMapper;
import com.supplychain.module.system.service.PermissionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 后台账号权限查询服务实现
 *
 * @author supply-chain
 * @since 2026-11-05
 */
@Service
@RequiredArgsConstructor
public class PermissionServiceImpl implements PermissionService {

    private final SysUserMapper sysUserMapper;
    private final SysRoleMapper sysRoleMapper;
    private final SysRoleMenuMapper sysRoleMenuMapper;
    private final SysMenuMapper sysMenuMapper;

    @Override
    public List<String> getRoleCodes(Long userId) {
        SysRole role = getEnabledRole(userId);
        return role == null ? Collections.emptyList() : List.of(role.getRoleCode());
    }

    @Override
    public List<String> getPermissionCodes(Long userId) {
        SysRole role = getEnabledRole(userId);
        if (role == null) {
            return Collections.emptyList();
        }
        List<Long> menuIds = expandWithAncestors(sysRoleMenuMapper.selectMenuIdsByRoleId(role.getId()));
        if (menuIds.isEmpty()) {
            return Collections.emptyList();
        }
        List<SysMenu> menus = sysMenuMapper.selectList(new LambdaQueryWrapper<SysMenu>()
                .in(SysMenu::getId, menuIds)
                .eq(SysMenu::getStatus, StatusEnum.CommontStatus.ENABLED.getValue())
                .isNotNull(SysMenu::getPermission)
                .ne(SysMenu::getPermission, ""));
        return menus.stream()
                .map(SysMenu::getPermission)
                .filter(StrUtil::isNotBlank)
                .distinct()
                .toList();
    }

    @Override
    public List<Long> expandWithAncestors(Collection<Long> menuIds) {
        if (menuIds == null || menuIds.isEmpty()) {
            return Collections.emptyList();
        }
        Map<Long, Long> parentMap = new HashMap<>();
        for (SysMenu menu : sysMenuMapper.selectList(null)) {
            parentMap.put(menu.getId(), menu.getParentId() == null ? 0L : menu.getParentId());
        }
        Set<Long> expanded = new LinkedHashSet<>();
        for (Long menuId : menuIds) {
            Long current = menuId;
            while (current != null && current != 0L
                    && parentMap.containsKey(current) && expanded.add(current)) {
                current = parentMap.get(current);
            }
        }
        return new ArrayList<>(expanded);
    }

    @Override
    public SysRole getEnabledRole(Long userId) {
        if (userId == null) {
            return null;
        }
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null || user.getRoleId() == null
                || !StatusEnum.CommontStatus.ENABLED.getValue().equals(user.getStatus())) {
            return null;
        }
        SysRole role = sysRoleMapper.selectById(user.getRoleId());
        if (role == null || !StatusEnum.CommontStatus.ENABLED.getValue().equals(role.getStatus())) {
            return null;
        }
        return role;
    }
}
