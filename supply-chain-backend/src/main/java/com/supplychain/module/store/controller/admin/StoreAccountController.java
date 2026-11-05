package com.supplychain.module.store.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.module.store.entity.StoreAccount;
import com.supplychain.module.store.service.StoreAccountService;
import com.supplychain.module.store.vo.StoreAccountSaveVO;
import com.supplychain.module.store.vo.StoreAccountUpdateVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

/**
 * 门店账号管理 Controller
 *
 * @author supply-chain
 * @since 2026-06-29
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/store-account")
@SaCheckPermission("store:view")
@Tag(name = "StoreAccountController", description = "门店账号管理")
@RequiredArgsConstructor
public class StoreAccountController {

    /** 门店账号业务服务，负责账号分页、维护及密码重置 */
    private final StoreAccountService storeAccountService;

    @GetMapping("/list")
    @Operation(summary = "门店账号列表")
    public Result<PageResult<StoreAccount>> list(@Valid PageParam param,
                                                @RequestParam(required = false) Long storeId) {
        return Result.success(storeAccountService.page(param, storeId));
    }

    @GetMapping("/{id}")
    @Operation(summary = "获取账号详情")
    public Result<StoreAccount> detail(@PathVariable Long id) {
        return Result.success(storeAccountService.getById(id));
    }

    @PostMapping("/save")
    @SaCheckPermission("store:account:edit")
    @Operation(summary = "新增门店账号")
    @OperationLog(module = "门店管理", operationType = "新增", description = "新增门店账号: #{#vo.username}")
    public Result<Void> save(@Valid @RequestBody StoreAccountSaveVO vo) {
        storeAccountService.save(vo);
        return Result.success();
    }

    @PutMapping("/update")
    @SaCheckPermission("store:account:edit")
    @Operation(summary = "编辑门店账号")
    @OperationLog(module = "门店管理", operationType = "修改", description = "修改门店账号: #{#vo.username}")
    public Result<Void> update(@Valid @RequestBody StoreAccountUpdateVO vo) {
        storeAccountService.update(vo);
        return Result.success();
    }

    @PostMapping("/{id}/toggle-status")
    @SaCheckPermission("store:account:edit")
    @Operation(summary = "启用/禁用账号")
    @OperationLog(module = "门店管理", operationType = "状态切换", description = "切换门店账号状态")
    public Result<Void> toggleStatus(@PathVariable Long id,
                                     @RequestParam String status) {
        storeAccountService.updateStatus(id, status);
        return Result.success();
    }

    @PostMapping("/{id}/reset-password")
    @SaCheckPermission("store:account:edit")
    @Operation(summary = "重置密码")
    @OperationLog(module = "门店管理", operationType = "密码重置", description = "重置门店账号密码")
    public Result<Void> resetPassword(@PathVariable Long id) {
        storeAccountService.resetPassword(id);
        return Result.success();
    }
}