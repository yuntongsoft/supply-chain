package com.supplychain.module.system.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.core.bean.BeanUtil;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.module.system.dto.AdminUserDTO;
import com.supplychain.module.system.entity.SysUser;
import com.supplychain.module.system.service.SysUserService;
import com.supplychain.module.system.vo.SysUserCreateVO;
import com.supplychain.module.system.vo.SysUserUpdateVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

/**
 * 管理后台 - 系统用户管理 Controller
 *
 * @author supply-chain
 * @since 2026-06-12
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/system/user")
@SaCheckPermission("system:user:view")
@Tag(name = "SysUserController", description = "系统用户管理")
@RequiredArgsConstructor
public class SysUserController {

    /** 用户服务，负责后台账号的增删改查与密码处理 */
    private final SysUserService sysUserService;

    @GetMapping("/list")
    @Operation(summary = "用户列表")
    public Result<PageResult<AdminUserDTO>> list(@Valid PageParam param,
                                            @RequestParam(required = false) String keyword,
                                            @RequestParam(required = false) String phone,
                                            @RequestParam(required = false) Long roleId,
                                            @RequestParam(required = false) Integer status) {
        log.info("[系统用户列表查询] 接收请求，参数: pageNum={}, pageSize={}, keyword={}, roleId={}, status={}", 
                param.getPageNum(), param.getPageSize(), keyword, roleId, status);
        
        PageResult<AdminUserDTO> result = sysUserService.page(param, keyword, phone, roleId, status);
        
        log.info("[系统用户列表查询] 查询完成，总数: {}, 当前页记录数: {}", result.getTotal(), result.getRecords().size());
        return Result.success(result);
    }

    @GetMapping("/{id}")
    @Operation(summary = "用户详情")
    public Result<AdminUserDTO> detail(@PathVariable Long id) {
        log.info("[系统用户详情查询] 接收请求，ID: {}", id);
        
        AdminUserDTO dto = sysUserService.getById(id);
        
        log.info("[系统用户详情查询] 查询完成，用户名: {}", dto.getUsername());
        return Result.success(dto);
    }

    @PostMapping("/save")
    @SaCheckPermission("system:user:add")
    @Operation(summary = "新增用户")
    @OperationLog(module = "用户管理", operationType = "新增", description = "新增用户: #{#vo.username}")
    public Result<Void> save(@Valid @RequestBody SysUserCreateVO vo) {
        log.info("[系统用户新增] 接收请求，用户名: {}", vo.getUsername());
        
        // 指定角色即授权，防止仅有用户管理权限的账号创建超级管理员
        if (vo.getRoleId() != null) {
            StpUtil.checkPermission("system:role:assign");
        }
        
        // 转换为Entity
        SysUser user = BeanUtil.copyProperties(vo, SysUser.class);
        user.setStatus(vo.getStatus() != null ? vo.getStatus() : StatusEnum.CommontStatus.ENABLED.getValue());
        sysUserService.save(user);
        
        log.info("[系统用户新增] 新增成功，用户名: {}", vo.getUsername());
        return Result.success();
    }

    @PutMapping("/update")
    @SaCheckPermission("system:user:edit")
    @Operation(summary = "编辑用户")
    @OperationLog(module = "用户管理", operationType = "修改", description = "修改用户信息: #{#vo.username}")
    public Result<Void> update(@Valid @RequestBody SysUserUpdateVO vo) {
        log.info("[系统用户更新] 接收请求，用户ID: {}", vo.getId());
        
        if (vo.getId() == null) {
            throw new BusinessException("PARAM_ERROR", "用户ID不能为空");
        }
        
        // 先查询现有用户信息
        AdminUserDTO existingUser = sysUserService.getById(vo.getId());
        
        // 变更角色即授权，防止通过编辑用户提升权限
        if (vo.getRoleId() != null && !vo.getRoleId().equals(existingUser.getRoleId())) {
            StpUtil.checkPermission("system:role:assign");
        }
        
        // 转换为Entity，只更新非空字段
        SysUser user = new SysUser();
        user.setId(vo.getId());
        user.setUsername(vo.getUsername() != null ? vo.getUsername() : existingUser.getUsername());
        user.setRealName(vo.getRealName() != null ? vo.getRealName() : existingUser.getRealName());
        user.setPhone(vo.getPhone() != null ? vo.getPhone() : existingUser.getPhone());
        user.setEmail(vo.getEmail() != null ? vo.getEmail() : existingUser.getEmail());
        user.setRoleId(vo.getRoleId() != null ? vo.getRoleId() : existingUser.getRoleId());
        user.setStatus(vo.getStatus() != null ? vo.getStatus() : existingUser.getStatus());
        
        sysUserService.update(user);
        
        log.info("[系统用户更新] 更新成功，用户ID: {}", vo.getId());
        return Result.success();
    }

    @PostMapping("/{id}/toggle-status")
    @SaCheckPermission("system:user:edit")
    @Operation(summary = "启用/禁用用户")
    @OperationLog(module = "用户管理", operationType = "状态切换", description = "切换用户状态")
    public Result<Void> toggleStatus(@PathVariable Long id) {
        log.info("[系统用户状态切换] 接收请求，用户ID: {}", id);
        
        // 不能禁自己
        long currentUserId = StpUtil.getLoginIdAsLong();
        if (currentUserId == id) {
            log.warn("[系统用户状态切换] 尝试禁用当前登录用户，用户ID: {}", id);
            throw new BusinessException("OPERATION_NOT_ALLOWED", "不能禁用当前登录用户");
        }
        
        // 获取当前状态并切换
        AdminUserDTO user = sysUserService.getById(id);
        String newStatus = user.getStatus() != null && StatusEnum.CommontStatus.ENABLED.getValue().equals(user.getStatus()) ?
                StatusEnum.CommontStatus.DISABLED.getValue() : StatusEnum.CommontStatus.ENABLED.getValue();
        
        sysUserService.updateStatus(id, newStatus);
        
        log.info("[系统用户状态切换] 切换成功，用户ID: {}, 新状态: {}", id, newStatus);
        return Result.success();
    }

    @PostMapping("/{id}/reset-password")
    @SaCheckPermission("system:user:reset-password")
    @Operation(summary = "重置密码")
    @OperationLog(module = "用户管理", operationType = "密码重置", description = "重置用户密码")
    public Result<String> resetPassword(@PathVariable Long id) {
        log.info("[系统用户密码重置] 接收请求，用户ID: {}", id);
        
        // Service层已经做了存在性校验
        String newPassword = sysUserService.resetPassword(id);
        
        log.info("[系统用户密码重置] 重置成功，用户ID: {}", id);
        return Result.success(newPassword);
    }

    @DeleteMapping("/{id}")
    @SaCheckPermission("system:user:delete")
    @Operation(summary = "删除用户")
    @OperationLog(module = "用户管理", operationType = "删除", description = "删除用户")
    public Result<Void> delete(@PathVariable Long id) {
        log.info("[系统用户删除] 接收请求，用户ID: {}", id);
        
        // 不能删自己
        long currentUserId = StpUtil.getLoginIdAsLong();
        if (currentUserId == id) {
            log.warn("[系统用户删除] 尝试删除当前登录用户，用户ID: {}", id);
            throw new BusinessException("OPERATION_NOT_ALLOWED", "不能删除当前登录用户");
        }
        
        // Service层已经做了存在性校验
        sysUserService.delete(id);
        
        log.info("[系统用户删除] 删除成功，用户ID: {}", id);
        return Result.success();
    }
}