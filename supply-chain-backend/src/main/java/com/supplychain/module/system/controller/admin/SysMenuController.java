package com.supplychain.module.system.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.hutool.core.bean.BeanUtil;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.Result;
import com.supplychain.common.validation.CreateGroup;
import com.supplychain.module.system.entity.SysMenu;
import com.supplychain.module.system.service.SysMenuService;
import com.supplychain.module.system.vo.SysMenuSaveVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.groups.Default;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 管理后台 - 系统菜单管理 Controller
 *
 * @author supply-chain
 * @since 2026-06-12
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/system/menu")
@Tag(name = "SysMenuController", description = "系统菜单管理")
@RequiredArgsConstructor
public class SysMenuController {

    /** 菜单服务，负责菜单树、权限点与菜单维护 */
    private final SysMenuService sysMenuService;

    @GetMapping("/tree")
    @Operation(summary = "菜单树")
    public Result<List<SysMenu>> tree() {
        log.info("[菜单树查询] 开始查询");
        List<SysMenu> menuTree = sysMenuService.getMenuTree();
        log.info("[菜单树查询] 查询完成，菜单数: {}", menuTree.size());
        return Result.success(menuTree);
    }

    @GetMapping("/user-tree")
    @Operation(summary = "当前用户菜单树")
    public Result<List<SysMenu>> userTree() {
        log.info("[当前用户菜单树查询] 开始查询");
        List<SysMenu> menuTree = sysMenuService.getUserMenuTree();
        log.info("[当前用户菜单树查询] 查询完成，菜单数: {}", menuTree.size());
        return Result.success(menuTree);
    }

    @GetMapping("/user-permissions")
    @Operation(summary = "当前用户权限列表")
    public Result<List<String>> userPermissions() {
        log.info("[当前用户权限列表查询] 开始查询");
        List<String> permissions = sysMenuService.getUserPermissions();
        log.info("[当前用户权限列表查询] 查询完成，权限数: {}", permissions.size());
        return Result.success(permissions);
    }

    @GetMapping("/{id}")
    @SaCheckPermission("system:menu:view")
    @Operation(summary = "获取菜单详情")
    public Result<SysMenu> getById(@PathVariable Long id) {
        log.info("[菜单详情查询] 开始查询，ID: {}", id);
        SysMenu menu = sysMenuService.getById(id);
        log.info("[菜单详情查询] 查询完成，菜单名称: {}", menu.getMenuName());
        return Result.success(menu);
    }

    @PostMapping("/save")
    @SaCheckPermission("system:menu:add")
    @Operation(summary = "新增菜单")
    @OperationLog(module = "菜单管理", operationType = "新增", description = "新增菜单: #{#menu.menuName}")
    public Result<Void> save(@Validated({Default.class, CreateGroup.class}) @RequestBody SysMenuSaveVO menu) {
        sysMenuService.save(BeanUtil.copyProperties(menu, SysMenu.class));
        return Result.success();
    }

    @PutMapping("/update")
    @SaCheckPermission("system:menu:edit")
    @Operation(summary = "编辑菜单")
    @OperationLog(module = "菜单管理", operationType = "修改", description = "修改菜单: #{#menu.menuName}")
    public Result<Void> update(@Valid @RequestBody SysMenuSaveVO menu) {
        if (menu.getId() == null) {
            return Result.error(400, "菜单ID不能为空");
        }
        sysMenuService.update(BeanUtil.copyProperties(menu, SysMenu.class));
        return Result.success();
    }

    @DeleteMapping("/{id}")
    @SaCheckPermission("system:menu:delete")
    @Operation(summary = "删除菜单")
    @OperationLog(module = "菜单管理", operationType = "删除", description = "删除菜单")
    public Result<Void> delete(@PathVariable Long id) {
        sysMenuService.delete(id);
        return Result.success();
    }

    @PostMapping("/{id}/toggle-status")
    @SaCheckPermission("system:menu:edit")
    @Operation(summary = "启用/禁用菜单")
    @OperationLog(module = "菜单管理", operationType = "状态切换", description = "切换菜单状态")
    public Result<Void> toggleStatus(@PathVariable Long id) {
        sysMenuService.toggleStatus(id);
        return Result.success();
    }
}
