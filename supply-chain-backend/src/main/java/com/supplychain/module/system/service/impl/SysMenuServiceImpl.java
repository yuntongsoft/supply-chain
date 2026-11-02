package com.supplychain.module.system.service.impl;

import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.system.entity.SysMenu;
import com.supplychain.module.system.entity.SysUser;
import com.supplychain.module.system.mapper.SysMenuMapper;
import com.supplychain.module.system.mapper.SysRoleMenuMapper;
import com.supplychain.module.system.mapper.SysUserMapper;
import com.supplychain.module.system.service.SysMenuService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 系统菜单 Service 实现
 *
 * @author supply-chain
 * @since 2026-06-08
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SysMenuServiceImpl implements SysMenuService {

    /** 菜单 Mapper，操作 sys_menu 表 */
    private final SysMenuMapper sysMenuMapper;
    /** 用户 Mapper，用于按登录用户取角色ID */
    private final SysUserMapper sysUserMapper;
    /** 角色菜单关联 Mapper，用于取角色已分配的菜单ID */
    private final SysRoleMenuMapper sysRoleMenuMapper;

    /**
     * 查询全部菜单并按 parentId 组装成树，按排序号、ID 升序
     *
     * @return 顶级菜单列表，children 中递归填充子菜单
     */
    @Override
    public List<SysMenu> getMenuTree() {
        // MyBatis-Plus 自动添加 WHERE deleted = 0，无需手动指定
        List<SysMenu> allMenus = sysMenuMapper.selectList(
                new LambdaQueryWrapper<SysMenu>()
                        .orderByAsc(SysMenu::getSortOrder)
                        .orderByAsc(SysMenu::getId)
        );
        return buildMenuTree(allMenus, 0L);
    }

    /**
     * 递归找出指定父节点下的子菜单，并把结果写入各节点的 children
     *
     * @param menus 全量菜单列表
     * @param parentId 当前层级的父菜单ID
     * @return 该层级下的菜单列表
     */
    private List<SysMenu> buildMenuTree(List<SysMenu> menus, Long parentId) {
        List<SysMenu> result = new ArrayList<>();
        for (SysMenu menu : menus) {
            if (parentId.equals(menu.getParentId())) {
                List<SysMenu> children = buildMenuTree(menus, menu.getId());
                menu.setChildren(children);
                result.add(menu);
            }
        }
        return result;
    }

    /**
     * 按ID查询单个菜单，不存在时返回 null
     *
     * @param id 菜单ID
     * @return 菜单实体
     */
    @Override
    public SysMenu getById(Long id) {
        return sysMenuMapper.selectById(id);
    }

    /**
     * 新增菜单，父菜单、排序号、状态、可见性、菜单类型未填时补默认值
     *
     * @param menu 菜单实体
     */
    @Override
    public void save(SysMenu menu) {
        if (menu.getParentId() == null) {
            menu.setParentId(0L);
        }
        if (menu.getSortOrder() == null) {
            menu.setSortOrder(0);
        }
        if (menu.getStatus() == null) {
            menu.setStatus(StatusEnum.CommontStatus.ENABLED.getValue());
        }
        if (menu.getVisible() == null) {
            menu.setVisible(StatusEnum.VisibleStatus.ENABLED.getValue());
        }
        if (StrUtil.isBlank(menu.getMenuType())) {
            menu.setMenuType("menu");
        }
        // MyBatis-Plus 自动设置 deleted = 0，无需手动指定
        sysMenuMapper.insert(menu);
        log.info("新增菜单: {}", menu.getMenuName());
    }

    /**
     * 更新菜单，仅覆盖传入的非空字段
     *
     * @param menu 菜单实体，需携带ID
     */
    @Override
    public void update(SysMenu menu) {
        sysMenuMapper.updateById(menu);
        log.info("更新菜单: {}", menu.getMenuName());
    }

    /**
     * 删除菜单，存在子菜单时拒绝删除，删除为逻辑删除
     *
     * @param id 菜单ID
     */
    @Override
    public void delete(Long id) {
        // MyBatis-Plus 自动添加 WHERE deleted = 0，无需手动指定
        List<SysMenu> children = sysMenuMapper.selectList(
                new LambdaQueryWrapper<SysMenu>()
                        .eq(SysMenu::getParentId, id)
        );
        if (!children.isEmpty()) {
            throw new BusinessException("存在子菜单，无法删除");
        }
        // MyBatis-Plus 自动执行逻辑删除：UPDATE SET deleted = 1 WHERE id = ?
        sysMenuMapper.deleteById(id);
        log.info("删除菜单ID: {}", id);
    }

    /**
     * 在启用与禁用之间切换菜单状态，菜单不存在时抛出异常
     *
     * @param id 菜单ID
     */
    @Override
    public void toggleStatus(Long id) {
        SysMenu menu = sysMenuMapper.selectById(id);
        if (menu == null) {
            throw new BusinessException("菜单不存在");
        }
        SysMenu update = new SysMenu();
        update.setId(id);
        update.setStatus(StatusEnum.CommontStatus.ENABLED.getValue().equals(menu.getStatus()) ? StatusEnum.CommontStatus.DISABLED.getValue() : StatusEnum.CommontStatus.ENABLED.getValue());
        sysMenuMapper.updateById(update);
        log.info("切换菜单状态: id={}, newStatus={}", id, update.getStatus());
    }

    /**
     * 按当前登录用户的角色取已分配菜单，过滤掉禁用与隐藏项后组装成树
     *
     * @return 当前用户可见的菜单树，未登录或无角色时返回空列表
     */
    @Override
    public List<SysMenu> getUserMenuTree() {
        log.info("[获取用户菜单树] 开始查询");
        
        // 1. 获取当前登录用户ID
        Long userId = StpUtil.getLoginIdAsLong();
        log.debug("[获取用户菜单树] 当前用户ID: {}", userId);
        
        // 2. 查询用户信息获取角色ID
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null || user.getRoleId() == null) {
            log.warn("[获取用户菜单树] 用户不存在或未分配角色，用户ID: {}", userId);
            return Collections.emptyList();
        }
        
        // 3. 根据角色ID查询菜单ID列表
        List<Long> menuIds = sysRoleMenuMapper.selectMenuIdsByRoleId(user.getRoleId());
        if (menuIds.isEmpty()) {
            log.warn("[获取用户菜单树] 角色未分配菜单，角色ID: {}", user.getRoleId());
            return Collections.emptyList();
        }
        
        log.debug("[获取用户菜单树] 角色菜单数: {}", menuIds.size());
        
        // 4. 批量查询菜单详情（只查询启用的、可见的菜单）
        List<SysMenu> allMenus = sysMenuMapper.selectList(
                new LambdaQueryWrapper<SysMenu>()
                        .in(SysMenu::getId, menuIds)
                        .eq(SysMenu::getStatus, StatusEnum.CommontStatus.ENABLED.getValue())  // 启用
                        .eq(SysMenu::getVisible, 0)  // 可见
                        .orderByAsc(SysMenu::getSortOrder)
                        .orderByAsc(SysMenu::getId));
        
        // 5. 构建菜单树
        List<SysMenu> menuTree = buildMenuTree(allMenus, 0L);
        
        log.info("[获取用户菜单树] 查询完成，菜单树节点数: {}", menuTree.size());
        return menuTree;
    }

    /**
     * 汇总当前登录用户角色下所有启用菜单的权限标识，去重后返回，供前端控制按钮权限
     *
     * @return 权限标识列表，如 system:user:view
     */
    @Override
    public List<String> getUserPermissions() {
        log.info("[获取用户权限列表] 开始查询");
        
        // 1. 获取当前登录用户ID
        Long userId = StpUtil.getLoginIdAsLong();
        log.debug("[获取用户权限列表] 当前用户ID: {}", userId);
        
        // 2. 查询用户信息获取角色ID
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null || user.getRoleId() == null) {
            log.warn("[获取用户权限列表] 用户不存在或未分配角色，用户ID: {}", userId);
            return Collections.emptyList();
        }
        
        // 3. 根据角色ID查询菜单ID列表
        List<Long> menuIds = sysRoleMenuMapper.selectMenuIdsByRoleId(user.getRoleId());
        if (menuIds.isEmpty()) {
            log.warn("[获取用户权限列表] 角色未分配菜单，角色ID: {}", user.getRoleId());
            return Collections.emptyList();
        }
        
        // 4. 查询这些菜单的权限标识（只查询有 permission 字段的按钮类型）
        List<SysMenu> menus = sysMenuMapper.selectList(
                new LambdaQueryWrapper<SysMenu>()
                        .in(SysMenu::getId, menuIds)
                        .eq(SysMenu::getStatus, StatusEnum.CommontStatus.ENABLED.getValue())  // 启用
                        .isNotNull(SysMenu::getPermission)
                        .ne(SysMenu::getPermission, ""));
        
        // 5. 提取权限标识列表
        List<String> permissions = menus.stream()
                .map(SysMenu::getPermission)
                .filter(StrUtil::isNotBlank)
                .distinct()
                .collect(Collectors.toList());
        
        log.info("[获取用户权限列表] 查询完成，权限数: {}", permissions.size());
        return permissions;
    }
}
