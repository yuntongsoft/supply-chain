package com.supplychain.module.system.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.hutool.core.bean.BeanUtil;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.validation.CreateGroup;
import com.supplychain.module.system.entity.SysRole;
import com.supplychain.module.system.service.SysRoleService;
import com.supplychain.module.system.vo.SysRoleSaveVO;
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
 * 管理后台 - 系统角色管理 Controller
 *
 * @author supply-chain
 * @since 2026-06-17
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/system/role")
@SaCheckPermission("system:role:view")
@Tag(name = "SysRoleController", description = "系统角色管理")
@RequiredArgsConstructor
public class SysRoleController {

    /** 角色服务，负责角色维护及菜单权限分配 */
    private final SysRoleService sysRoleService;

    @GetMapping("/list")
    @Operation(summary = "角色列表")
    public Result<PageResult<SysRole>> list(@Valid PageParam param,
                                            @RequestParam(required = false) String keyword,
                                            @RequestParam(required = false) String status) {
        log.info("[角色列表查询接口] 接收请求，参数: pageNum={}, pageSize={}, keyword={}, status={}",
                param.getPageNum(), param.getPageSize(), keyword,status);
        
        PageResult<SysRole> result = sysRoleService.page(param, keyword,status);
        
        log.info("[角色列表查询接口] 返回完成，总数: {}, 当前页记录数: {}", result.getTotal(), result.getRecords().size());
        return Result.success(result);
    }

    @GetMapping("/all")
    @Operation(summary = "所有角色（不分页）")
    public Result<List<SysRole>> all() {
        log.info("[所有角色查询接口] 接收请求");
        
        List<SysRole> roles = sysRoleService.listAll();
        
        log.info("[所有角色查询接口] 返回完成，角色数: {}", roles.size());
        return Result.success(roles);
    }

    @PostMapping("/save")
    @SaCheckPermission("system:role:add")
    @Operation(summary = "新增角色")
    @OperationLog(module = "角色管理", operationType = "新增", description = "新增角色: #{#role.roleName}")
    public Result<Void> save(@Validated({Default.class, CreateGroup.class}) @RequestBody SysRoleSaveVO role) {
        log.info("[角色新增接口] 接收请求，名称: {}", role.getRoleName());

        sysRoleService.save(BeanUtil.copyProperties(role, SysRole.class));
        
        log.info("[角色新增接口] 处理完成，ID: {}, 名称: {}", role.getId(), role.getRoleName());
        return Result.success();
    }

    @PutMapping("/update")
    @SaCheckPermission("system:role:edit")
    @Operation(summary = "编辑角色")
    @OperationLog(module = "角色管理", operationType = "修改", description = "修改角色信息: #{#role.roleName}")
    public Result<Void> update(@Valid @RequestBody SysRoleSaveVO role) {
        log.info("[角色更新接口] 接收请求，ID: {}", role.getId());

        if (role.getId() == null) {
            throw new BusinessException("PARAM_ERROR", "角色ID不能为空");
        }

        sysRoleService.update(BeanUtil.copyProperties(role, SysRole.class));
        
        log.info("[角色更新接口] 处理完成，ID: {}", role.getId());
        return Result.success();
    }

    @DeleteMapping("/{id}")
    @SaCheckPermission("system:role:delete")
    @Operation(summary = "删除角色")
    @OperationLog(module = "角色管理", operationType = "删除", description = "删除角色")
    public Result<Void> delete(@PathVariable Long id) {
        log.info("[角色删除接口] 接收请求，ID: {}", id);
        
        sysRoleService.delete(id);
        
        log.info("[角色删除接口] 处理完成，ID: {}", id);
        return Result.success();
    }

    @PostMapping("/{id}/toggle-status")
    @SaCheckPermission("system:role:edit")
    @Operation(summary = "启用/禁用角色")
    @OperationLog(module = "角色管理", operationType = "状态切换", description = "切换角色状态")
    public Result<Void> toggleStatus(@PathVariable Long id) {
        log.info("[角色状态切换接口] 接收请求，ID: {}", id);
        
        sysRoleService.toggleStatus(id);
        
        log.info("[角色状态切换接口] 处理完成，ID: {}", id);
        return Result.success();
    }

    @PostMapping("/{id}/assign-permissions")
    @SaCheckPermission("system:role:assign")
    @Operation(summary = "分配菜单/权限")
    @OperationLog(module = "角色管理", operationType = "权限分配", description = "分配菜单/权限", recordParams = true)
    public Result<Void> assignPermissions(@PathVariable Long id, @RequestBody List<Long> menuIds) {
        log.info("[角色权限分配接口] 接收请求，角色ID: {}, 菜单/权限数: {}", id, menuIds != null ? menuIds.size() : 0);
        if (menuIds == null || menuIds.isEmpty()) {
            throw new BusinessException("PARAM_ERROR", "请选择要分配的菜单");
        }
        
        sysRoleService.assignPermissions(id, menuIds);
        
        log.info("[角色权限分配接口] 处理完成，角色ID: {}", id);
        return Result.success();
    }

    @GetMapping("/{id}/assigned-menus")
    @Operation(summary = "查询角色已分配的菜单ID列表")
    public Result<List<Long>> getAssignedMenus(@PathVariable Long id) {
        log.info("[角色已分配菜单查询接口] 接收请求，角色ID: {}", id);
        
        List<Long> menuIds = sysRoleService.getAssignedMenuIds(id);
        
        log.info("[角色已分配菜单查询接口] 返回完成，菜单数: {}", menuIds.size());
        return Result.success(menuIds);
    }
}