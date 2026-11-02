package com.supplychain.module.supplier.controller.supplier;

import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.Result;
import com.supplychain.module.supplier.dto.SupplierLoginDTO;
import com.supplychain.module.supplier.entity.Supplier;
import com.supplychain.module.supplier.service.SupplierAuthService;
import com.supplychain.module.supplier.vo.SupplierChangePasswordVO;
import com.supplychain.module.supplier.vo.SupplierLoginVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

/**
 * 供应商小程序端 - 认证 Controller
 * 处理供应商账号登录、登出、获取信息、修改密码等认证相关操作
 *
 * @author supply-chain
 * @since 2026-06-02
 */
@Slf4j
@RestController
@RequestMapping("/api/supplier/auth")
@Tag(name = "SupplierAuthController", description = "供应商端认证管理")
@RequiredArgsConstructor
public class SupplierAuthController {

    /** 供应商认证服务，负责登录、登出、当前供应商读取与密码修改 */
    private final SupplierAuthService supplierAuthService;

    /**
     * 供应商账号登录
     *
     * @param vo 登录请求，包含 username 和 password
     * @return 登录结果，包含 token、账号信息、供应商信息
     */
    @PostMapping("/login")
    @Operation(summary = "供应商账号登录")
    @OperationLog(module = "认证管理", operationType = "登录", description = "供应商账号登录: #{#vo.username}")
    public Result<SupplierLoginDTO> login(@Valid @RequestBody SupplierLoginVO vo) {
        log.info("[供应商登录] 接收登录请求, username: {}", vo.getUsername());
        
        SupplierLoginDTO result = supplierAuthService.login(vo);
        
        log.info("[供应商登录] 登录成功, account: {}, supplierId: {}", vo.getUsername(), result.getSupplierId());
        return Result.success(result);
    }

    /**
     * 供应商账号登出
     *
     * @return 登出结果
     */
    @PostMapping("/logout")
    @Operation(summary = "登出")
    @OperationLog(module = "认证管理", operationType = "登出", description = "供应商账号登出")
    public Result<Void> logout() {
        log.info("[供应商登出] 接收登出请求");
        supplierAuthService.logout();
        log.info("[供应商登出] 登出成功");
        return Result.success();
    }

    /**
     * 获取当前供应商信息
     *
     * @return 供应商详细信息
     */
    @GetMapping("/info")
    @Operation(summary = "获取当前供应商信息")
    public Result<Supplier> info() {
        log.debug("[获取供应商信息] 接收请求");
        
        Supplier supplier = supplierAuthService.getCurrentSupplier();
        
        log.debug("[获取供应商信息] 获取成功, supplierId: {}", supplier.getId());
        return Result.success(supplier);
    }

    /**
     * 修改密码
     *
     * @param vo 修改密码参数，包含旧密码、新密码、确认密码
     * @return 修改结果
     */
    @PostMapping("/change-password")
    @Operation(summary = "修改密码")
    @OperationLog(module = "认证管理", operationType = "密码修改", description = "供应商账号修改密码")
    public Result<Void> changePassword(@Valid @RequestBody SupplierChangePasswordVO vo) {
        log.info("[修改密码] 接收修改密码请求");
        
        supplierAuthService.changePassword(vo);
        
        log.info("[修改密码] 修改成功");
        return Result.success();
    }
}