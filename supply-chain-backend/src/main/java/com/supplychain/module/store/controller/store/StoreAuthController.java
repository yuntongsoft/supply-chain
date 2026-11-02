package com.supplychain.module.store.controller.store;

import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.Result;
import com.supplychain.module.store.dto.StoreLoginDTO;
import com.supplychain.module.store.service.StoreAuthService;
import com.supplychain.module.store.vo.StoreChangePasswordVO;
import com.supplychain.module.store.vo.StoreLoginVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

/**
 * 门店小程序端 - 认证 Controller
 *
 * @author supply-chain
 * @since 2026-06-26
 */
@Slf4j
@RestController
@RequestMapping("/api/store/auth")
@Tag(name = "StoreAuthController", description = "门店端认证管理")
@RequiredArgsConstructor
public class StoreAuthController {

    /** 门店端认证服务，负责登录、登出与密码修改 */
    private final StoreAuthService storeAuthService;

    @PostMapping("/login")
    @Operation(summary = "门店账号登录")
    @OperationLog(module = "认证管理", operationType = "登录", description = "门店账号登录: #{#vo.username}")
    public Result<StoreLoginDTO> login(@Valid @RequestBody StoreLoginVO vo) {
        StoreLoginDTO loginResult = storeAuthService.login(vo);
        
        log.info("门店账号登录成功, account: {}, storeId: {}", vo.getUsername(), loginResult.getStoreId());
        return Result.success(loginResult);
    }

    @PostMapping("/logout")
    @Operation(summary = "登出")
    @OperationLog(module = "认证管理", operationType = "登出", description = "门店账号登出")
    public Result<Void> logout() {
        storeAuthService.logout();
        return Result.success();
    }

    @PostMapping("/change-password")
    @Operation(summary = "修改密码")
    @OperationLog(module = "认证管理", operationType = "密码修改", description = "门店账号修改密码")
    public Result<Void> changePassword(@Valid @RequestBody StoreChangePasswordVO vo) {
        storeAuthService.changePassword(vo);
        log.info("门店账号修改密码成功");
        return Result.success();
    }
}
