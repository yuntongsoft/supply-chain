package com.supplychain.module.store.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.module.purchase.dto.PurchaseRequestDetailDTO;
import com.supplychain.module.store.dto.StorePurchaseOrderDTO;
import com.supplychain.module.store.dto.StoreStatisticsDTO;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.service.StorePurchaseRequestService;
import com.supplychain.module.store.service.StoreReceiveService;
import com.supplychain.module.store.service.StoreService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

/**
 * 门店管理 Controller
 *
 * @author supply-chain
 * @since 2026-06-29
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/store")
@SaCheckPermission("store:view")
@Tag(name = "StoreController", description = "门店管理")
@RequiredArgsConstructor
public class StoreController {

    /** 门店业务服务，负责门店档案维护、状态切换与统计 */
    private final StoreService storeService;
    /** 门店要货单服务，供管理后台按门店查询要货记录与详情 */
    private final StorePurchaseRequestService storePurchaseRequestService;
    private final StoreReceiveService storeReceiveService; // 注入Service而非Mapper

    @GetMapping("/list")
    @Operation(summary = "门店分页列表")
    public Result<PageResult<Store>> list(@Valid PageParam param,
                                          @RequestParam(required = false) String keyword,
                                          @RequestParam(required = false) String region,
                                          @RequestParam(required = false) String level,
                                          @RequestParam(required = false) Integer status) {
        return Result.success(storeService.page(param, keyword, region, level, status));
    }

    @GetMapping("/{id}")
    @Operation(summary = "获取门店详情")
    public Result<Store> detail(@PathVariable Long id) {
        return Result.success(storeService.getById(id));
    }

    @PostMapping("/save")
    @SaCheckPermission("store:edit")
    @Operation(summary = "新增门店")
    @OperationLog(module = "门店管理", operationType = "新增", description = "新增门店: #{#store.storeName}")
    public Result<Void> save(@Valid @RequestBody Store store) {
        storeService.save(store);
        return Result.success();
    }

    @PutMapping("/update")
    @SaCheckPermission("store:edit")
    @Operation(summary = "编辑门店")
    @OperationLog(module = "门店管理", operationType = "修改", description = "修改门店: #{#store.storeName}")
    public Result<Void> update(@Valid @RequestBody Store store) {
        storeService.update(store);
        return Result.success();
    }

    @PostMapping("/{id}/toggle-status")
    @SaCheckPermission("store:edit")
    @Operation(summary = "启用/禁用门店")
    @OperationLog(module = "门店管理", operationType = "状态切换", description = "切换门店状态")
    public Result<Void> toggleStatus(@PathVariable Long id,
                                     @RequestParam String status) {
        storeService.updateStatus(id, status);
        return Result.success();
    }

    @GetMapping("/{id}/statistics")
    @Operation(summary = "门店统计")
    public Result<StoreStatisticsDTO> statistics(@PathVariable Long id) {
        return Result.success(storeService.getStatistics(id));
    }

    @GetMapping("/{storeId}/request-list")
    @Operation(summary = "门店要货记录列表")
    public Result<PageResult<PurchaseRequestDetailDTO>> requestList(@PathVariable Long storeId,
                                                                     @Valid PageParam param) {
        log.info("[门店要货记录] 查询门店ID: {}, 页码: {}, 每页数量: {}", storeId, param.getPageNum(), param.getPageSize());
        // 使用StorePurchaseRequestService的getListForAdmin方法
        PageResult<PurchaseRequestDetailDTO> result = storePurchaseRequestService.getListForAdmin(storeId, param);
        return Result.success(result);
    }

    @GetMapping("/request/{id}")
    @Operation(summary = "要货单详情（管理后台）")
    public Result<PurchaseRequestDetailDTO> requestDetail(@PathVariable Long id) {
        log.info("[要货单详情] 查询要货单ID: {}", id);
        return Result.success(storePurchaseRequestService.getDetailForAdmin(id));
    }

    @GetMapping("/{storeId}/receive-list")
    @Operation(summary = "门店收货记录列表")
    public Result<PageResult<StorePurchaseOrderDTO>> receiveList(@PathVariable Long storeId,
                                                                  @Valid PageParam param) {
        // 调用Service层，避免在Controller中直接操作Mapper
        return Result.success(storeReceiveService.getReceiveList(storeId, param));
    }

    @DeleteMapping("/{id}")
    @SaCheckPermission("store:edit")
    @Operation(summary = "删除门店")
    @OperationLog(module = "门店管理", operationType = "删除", description = "删除门店")
    public Result<Void> delete(@PathVariable Long id) {
        storeService.delete(id);
        return Result.success();
    }
}
