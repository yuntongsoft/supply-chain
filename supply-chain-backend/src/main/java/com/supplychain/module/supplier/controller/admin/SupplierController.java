package com.supplychain.module.supplier.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.module.supplier.dto.SupplierBoundProductDTO;
import com.supplychain.module.supplier.dto.SupplierOrderRecordDTO;
import com.supplychain.module.supplier.dto.SupplierQuoteRecordDTO;
import com.supplychain.module.supplier.dto.SupplierStatisticsDTO;
import com.supplychain.module.supplier.entity.Supplier;
import com.supplychain.module.supplier.entity.SupplierAccount;
import com.supplychain.module.supplier.service.SupplierAccountService;
import com.supplychain.module.supplier.service.SupplierManagementService;
import com.supplychain.module.supplier.service.SupplierService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 供应商管理 Controller
 *
 * @author supply-chain
 * @since 2026-07-15
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/supplier")
@SaCheckPermission("supplier:view")
@Tag(name = "SupplierController", description = "供应商管理")
@RequiredArgsConstructor
public class SupplierController {

    /** 供应商主档服务，负责档案分页、维护、审核与删除 */
    private final SupplierService supplierService;
    /** 供应商账号服务，负责登录账号的维护与密码重置 */
    private final SupplierAccountService supplierAccountService;
    /** 供应商运营服务，负责商品绑定、状态切换与报价、订单、统计等经营数据 */
    private final SupplierManagementService supplierManagementService;

    @GetMapping("/list")
    @Operation(summary = "供应商分页列表")
    public Result<PageResult<Supplier>> list(@Valid PageParam param,
                                             @RequestParam(required = false) String keyword,
                                             @RequestParam(required = false) String level,
                                             @RequestParam(required = false) Integer status) {
        return Result.success(supplierService.page(param, keyword, level, status));
    }

    @GetMapping("/by-products")
    @Operation(summary = "根据商品获取供应商列表")
    public Result<List<Supplier>> getSuppliersByProducts(@RequestParam String productIds) {
        return Result.success(supplierManagementService.getSuppliersByProducts(productIds));
    }

    @GetMapping("/{id}")
    @Operation(summary = "获取供应商详情（含档案数据）")
    public Result<Supplier> detail(@PathVariable Long id) {
        Supplier supplier = supplierService.getById(id);
        return Result.success(supplier);
    }

    @PostMapping("/save")
    @SaCheckPermission("supplier:edit")
    @Operation(summary = "新增供应商")
    @OperationLog(module = "供应商管理", operationType = "新增", description = "新增供应商: #{#supplier.supplierName}")
    public Result<Void> save(@Valid @RequestBody Supplier supplier) {
        supplierService.save(supplier);
        return Result.success();
    }

    @PutMapping("/update")
    @SaCheckPermission("supplier:edit")
    @Operation(summary = "编辑供应商")
    @OperationLog(module = "供应商管理", operationType = "修改", description = "修改供应商: #{#supplier.supplierName}")
    public Result<Void> update(@Valid @RequestBody Supplier supplier) {
        supplierService.update(supplier);
        return Result.success();
    }

    @PostMapping("/{id}/audit")
    @SaCheckPermission("supplier:audit")
    @Operation(summary = "入驻审核")
    @OperationLog(module = "供应商管理", operationType = "审核", description = "供应商入驻审核")
    public Result<Void> audit(@PathVariable Long id,
                              @RequestParam String status) {
        supplierService.audit(id, status);
        return Result.success();
    }

    @PostMapping("/{id}/toggle-status")
    @SaCheckPermission("supplier:edit")
    @Operation(summary = "禁用/启用供应商")
    @OperationLog(module = "供应商管理", operationType = "状态切换", description = "切换供应商状态")
    public Result<Void> toggleStatus(@PathVariable Long id,
                                     @RequestParam String status) {
        supplierManagementService.toggleStatus(id, status);
        return Result.success();
    }

    @GetMapping("/{id}/bound-products")
    @Operation(summary = "反向商品关联（查看该供应商绑定的所有商品）")
    public Result<List<SupplierBoundProductDTO>> boundProducts(@PathVariable Long id) {
        return Result.success(supplierManagementService.getBoundProducts(id));
    }

    @GetMapping("/{id}/bound-products-paged")
    @Operation(summary = "供应商绑定商品列表（分页）")
    public Result<PageResult<SupplierBoundProductDTO>> boundProductsPaged(@PathVariable Long id, @Valid PageParam param) {
        return Result.success(supplierManagementService.getBoundProductsPaged(id, param));
    }

    @GetMapping("/{id}/account-list")
    @Operation(summary = "供应商账号列表")
    public Result<PageResult<SupplierAccount>> accountList(@Valid PageParam param, @PathVariable Long id) {
        return Result.success(supplierAccountService.page(param, id));
    }

    @GetMapping("/account/{accountId}")
    @Operation(summary = "获取供应商账号详情")
    public Result<SupplierAccount> accountDetail(@PathVariable Long accountId) {
        return Result.success(supplierAccountService.getById(accountId));
    }

    @PostMapping("/{id}/account-save")
    @SaCheckPermission("supplier:account:edit")
    @Operation(summary = "新增供应商账号")
    @OperationLog(module = "供应商管理", operationType = "新增", description = "新增供应商账号")
    public Result<Void> accountSave(@PathVariable Long id, @Valid @RequestBody SupplierAccount account) {
        account.setSupplierId(id);
        supplierAccountService.save(account);
        return Result.success();
    }

    @PutMapping("/account-update")
    @SaCheckPermission("supplier:account:edit")
    @Operation(summary = "编辑供应商账号")
    @OperationLog(module = "供应商管理", operationType = "修改", description = "修改供应商账号")
    public Result<Void> accountUpdate(@Valid @RequestBody SupplierAccount account) {
        supplierAccountService.update(account);
        return Result.success();
    }

    @PostMapping("/account/{accountId}/toggle-status")
    @SaCheckPermission("supplier:account:edit")
    @Operation(summary = "启用/禁用供应商账号")
    @OperationLog(module = "供应商管理", operationType = "状态切换", description = "切换供应商账号状态")
    public Result<Void> accountToggleStatus(@PathVariable Long accountId, @RequestParam String status) {
        supplierAccountService.updateStatus(accountId, status);
        return Result.success();
    }

    @PostMapping("/account/{accountId}/reset-password")
    @SaCheckPermission("supplier:account:edit")
    @Operation(summary = "重置供应商账号密码")
    @OperationLog(module = "供应商管理", operationType = "密码重置", description = "重置供应商账号密码")
    public Result<Void> accountResetPassword(@PathVariable Long accountId) {
        supplierAccountService.resetPassword(accountId);
        return Result.success();
    }

    @GetMapping("/{id}/statistics")
    @Operation(summary = "供应商统计数据")
    public Result<SupplierStatisticsDTO> statistics(@PathVariable Long id) {
        return Result.success(supplierManagementService.getStatistics(id));
    }

    @GetMapping("/{id}/quote-records")
    @Operation(summary = "供应商报价记录列表")
    public Result<PageResult<SupplierQuoteRecordDTO>> quoteRecords(@PathVariable Long id, @Valid PageParam param) {
        return Result.success(supplierManagementService.getQuoteRecords(id, param));
    }

    @GetMapping("/{id}/order-records")
    @Operation(summary = "供应商业务订单记录列表")
    public Result<PageResult<SupplierOrderRecordDTO>> orderRecords(@PathVariable Long id, @Valid PageParam param) {
        return Result.success(supplierManagementService.getOrderRecords(id, param));
    }

    @DeleteMapping("/{id}")
    @SaCheckPermission("supplier:edit")
    @Operation(summary = "删除供应商")
    @OperationLog(module = "供应商管理", operationType = "删除", description = "删除供应商")
    public Result<Void> delete(@PathVariable Long id) {
        supplierService.delete(id);
        return Result.success();
    }
}
