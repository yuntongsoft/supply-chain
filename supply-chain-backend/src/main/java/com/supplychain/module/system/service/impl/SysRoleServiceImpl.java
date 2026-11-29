package com.supplychain.module.system.service.impl;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.system.entity.SysNoticeConfig;
import com.supplychain.module.system.entity.SysRole;
import com.supplychain.module.system.entity.SysRoleMenu;
import com.supplychain.module.system.entity.SysUser;
import com.supplychain.module.system.mapper.SysRoleMapper;
import com.supplychain.module.system.mapper.SysRoleMenuMapper;
import com.supplychain.module.system.mapper.SysUserMapper;
import com.supplychain.module.system.service.PermissionService;
import com.supplychain.module.system.service.SysRoleService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.List;

/**
 * 系统角色 Service 实现
 *
 * @author supply-chain
 * @since 2026-06-08
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SysRoleServiceImpl implements SysRoleService {

    /** 角色 Mapper，操作 sys_role 表 */
    private final SysRoleMapper sysRoleMapper;
    /** 角色菜单关联 Mapper，维护 sys_role_menu 关联记录 */
    private final SysRoleMenuMapper sysRoleMenuMapper;
    /** 系统用户 Mapper，删除角色前检查是否仍被用户引用 */
    private final SysUserMapper sysUserMapper;
    /** 权限服务，用于补齐菜单上级 */
    private final PermissionService permissionService;

    /**
     * 分页查询角色，关键字匹配角色名称或编码，按排序号升序、创建时间倒序
     *
     * @param param 分页参数
     * @param keyword 关键字，模糊匹配角色名称与角色编码
     * @param status 状态，0 启用、1 禁用，为空不过滤
     * @return 角色分页结果
     */
    @Override
    public PageResult<SysRole> page(PageParam param, String keyword,String status) {
        Page<SysRole> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<SysRole> wrapper = new LambdaQueryWrapper<SysRole>()
                .eq(StrUtil.isNotBlank(status), SysRole::getStatus, status)
                .and(StrUtil.isNotBlank(keyword), w -> w
                        .like(SysRole::getRoleName, keyword)
                        .or()
                        .like(SysRole::getRoleCode, keyword))
                .orderByAsc(SysRole::getSortOrder)
                .orderByDesc(SysRole::getCreateTime);
        Page<SysRole> result = sysRoleMapper.selectPage(page, wrapper);
        return PageResult.of(result.getRecords(), result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    /**
     * 查询所有启用的角色，按排序号升序，供下拉选择使用
     *
     * @return 启用角色列表
     */
    @Override
    public List<SysRole> listAll() {
        return sysRoleMapper.selectList(
                new LambdaQueryWrapper<SysRole>()
                        .eq(SysRole::getStatus, 0)
                        .orderByAsc(SysRole::getSortOrder));
    }

    /**
     * 按ID查询角色，不存在时返回 null
     *
     * @param id 角色ID
     * @return 角色实体
     */
    @Override
    public SysRole getById(Long id) {
        return sysRoleMapper.selectById(id);
    }

    /**
     * 新增角色，未指定状态时默认启用
     *
     * @param role 角色实体
     */
    @Override
    public void save(SysRole role) {
        if (role.getStatus() == null) {
            role.setStatus(StatusEnum.CommontStatus.ENABLED.getValue());
        }
        sysRoleMapper.insert(role);
        log.info("新增角色: {}", role.getRoleName());
    }

    /**
     * 更新角色，先校验角色存在再按非空字段覆盖
     *
     * @param role 角色实体，需携带ID
     */
    @Override
    public void update(SysRole role) {
        SysRole existing = sysRoleMapper.selectById(role.getId());
        if (existing == null) {
            throw new BusinessException("角色不存在");
        }
        sysRoleMapper.updateById(role);
        log.info("更新角色: {}", role.getRoleName());
    }

    /**
     * 按ID删除角色（逻辑删除），同时清理角色菜单关联。
     * 内置超级管理员角色、仍被用户引用的角色不允许删除
     *
     * @param id 角色ID
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        SysRole role = sysRoleMapper.selectById(id);
        if (role == null) {
            throw new BusinessException("角色不存在");
        }
        if ("SUPER_ADMIN".equals(role.getRoleCode())) {
            throw new BusinessException("超级管理员角色不允许删除");
        }
        long userCount = sysUserMapper.selectCount(
                new LambdaQueryWrapper<SysUser>().eq(SysUser::getRoleId, id));
        if (userCount > 0) {
            throw new BusinessException("该角色下还有 " + userCount + " 个用户，请先调整用户角色");
        }
        sysRoleMapper.deleteById(id);
        sysRoleMenuMapper.deleteByRoleId(id);
        log.info("删除角色ID: {}", id);
    }

    /**
     * 在启用与禁用之间切换角色状态，角色不存在时抛出异常
     *
     * @param id 角色ID
     */
    @Override
    public void toggleStatus(Long id) {
        SysRole role = sysRoleMapper.selectById(id);
        if (role == null) {
            throw new BusinessException("角色不存在");
        }
        SysRole update = new SysRole();
        update.setId(id);
        update.setStatus(StatusEnum.CommontStatus.ENABLED.getValue().equals(role.getStatus()) ?StatusEnum.CommontStatus.DISABLED.getValue() : StatusEnum.CommontStatus.ENABLED.getValue());
        sysRoleMapper.updateById(update);
        log.info("切换角色状态: id={}, newStatus={}", id, update.getStatus());
    }

    /**
     * 重新分配角色菜单，传空列表即清空全部权限
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void assignPermissions(Long roleId, List<Long> permissionIds) {
        SysRole role = sysRoleMapper.selectById(roleId);
        if (role == null) {
            throw new BusinessException("角色不存在");
        }

        // 补齐上级，避免只勾选子节点时菜单树缺父级
        List<Long> finalMenuIds = permissionService.expandWithAncestors(permissionIds);

        sysRoleMenuMapper.deleteByRoleId(roleId);
        if (!finalMenuIds.isEmpty()) {
            List<SysRoleMenu> list = finalMenuIds.stream()
                    .map(menuId -> SysRoleMenu.builder().roleId(roleId).menuId(menuId).build())
                    .toList();
            sysRoleMenuMapper.batchInsert(list);
        }

        log.info("分配角色权限完成, roleId: {}, 菜单数: {}", roleId, finalMenuIds.size());
    }

    /**
     * 查询角色已分配的菜单ID列表，角色不存在时返回空列表
     *
     * @param roleId 角色ID
     * @return 菜单ID列表
     */
    @Override
    public List<Long> getAssignedMenuIds(Long roleId) {
        log.info("[查询角色已分配菜单] 开始查询，角色ID: {}", roleId);
        
        SysRole role = sysRoleMapper.selectById(roleId);
        if (role == null) {
            log.warn("[查询角色已分配菜单] 角色不存在，角色ID: {}", roleId);
            return Collections.emptyList();
        }

        // 补齐上级，保证回显与实际生效范围一致
        List<Long> menuIds = permissionService.expandWithAncestors(
                sysRoleMenuMapper.selectMenuIdsByRoleId(roleId));
        
        log.info("[查询角色已分配菜单] 查询完成，角色ID: {}, 菜单数: {}", roleId, menuIds.size());
        return menuIds;
    }
}
