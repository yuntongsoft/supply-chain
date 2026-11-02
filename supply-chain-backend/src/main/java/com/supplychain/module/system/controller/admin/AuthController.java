package com.supplychain.module.system.controller.admin;

import cn.dev33.satoken.stp.StpUtil;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.Result;
import com.supplychain.module.system.dto.AdminLoginDTO;
import com.supplychain.module.system.dto.AdminUserDTO;
import com.supplychain.module.system.service.SysUserService;
import com.supplychain.module.system.vo.AdminLoginVO;
import com.supplychain.module.system.vo.ChangePasswordVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

/**
 * 认证 Controller
 *
 * @author supply-chain
 * @since 2026-06-17
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/auth")
@Tag(name = "AuthController", description = "认证管理")
@RequiredArgsConstructor
public class AuthController {

    /** 用户服务，提供登录校验、当前用户信息与密码修改 */
    private final SysUserService sysUserService;

    @PostMapping("/login")
    @Operation(summary = "登录")
    @OperationLog(module = "认证管理", operationType = "登录", description = "用户登录: #{#vo.username}")
    public Result<AdminLoginDTO> login(@Valid @RequestBody AdminLoginVO vo) {
        return Result.success(sysUserService.login(vo.getUsername(), vo.getPassword()));
    }

    @PostMapping("/logout")
    @Operation(summary = "登出")
    @OperationLog(module = "认证管理", operationType = "登出", description = "用户登出")
    public Result<Void> logout() {
        cn.dev33.satoken.stp.StpUtil.logout();
        return Result.success();
    }

    @GetMapping("/user-info")
    @Operation(summary = "获取当前用户信息")
    public Result<AdminUserDTO> userInfo() {
        return Result.success(sysUserService.getCurrentUserInfo());
    }

    @PutMapping("/change-password")
    @Operation(summary = "修改密码")
    @OperationLog(module = "认证管理", operationType = "修改密码", description = "修改密码")
    public Result<Void> changePassword(@Valid @RequestBody ChangePasswordVO vo) {
        Long userId = StpUtil.getLoginIdAsLong();
        sysUserService.changePassword(userId, vo.getOldPassword(), vo.getNewPassword());
        return Result.success();
    }
}
