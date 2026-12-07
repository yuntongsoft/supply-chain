package com.supplychain.module.purchase.controller.supplier;

import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.module.purchase.dto.PurchaseOrderAbnormalDTO;
import com.supplychain.module.purchase.dto.SupplierAbnormalDraftDTO;
import com.supplychain.module.purchase.service.PurchaseOrderAbnormalService;
import com.supplychain.module.purchase.vo.SupplierAbnormalResponseVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 供应商小程序 - 采购单异常管理 Controller
 *
 * @author supply-chain
 * @since 2026-07-03
 */
@Slf4j
@RestController
@RequestMapping("/api/supplier/purchase-order-abnormal")
@Tag(name = "SupplierPurchaseOrderAbnormalController", description = "供应商小程序-采购单异常管理")
@RequiredArgsConstructor
public class SupplierPurchaseOrderAbnormalController {

    /**
     * 采购单异常服务，提供异常响应、查询与供应商统计
     */
    private final PurchaseOrderAbnormalService abnormalService;

    @PostMapping("/respond/{abnormalId}")
    @Operation(summary = "供应商响应异常")
    @OperationLog(module = "供应商异常", operationType = "响应", description = "供应商响应异常，异常ID: #{#abnormalId}")
    public Result<Void> respond(@PathVariable Long abnormalId,
                                @Valid @RequestBody SupplierAbnormalResponseVO vo) {
        abnormalService.supplierRespond(abnormalId, vo);
        return Result.success();
    }

    @GetMapping("/my-list")
    @Operation(summary = "我的异常列表（当前供应商）")
    public Result<PageResult<PurchaseOrderAbnormalDTO>> myList(@Valid PageParam param,
                                                               @RequestParam(required = false) Integer abnormalStatus,
                                                               @RequestParam(required = false) String keyword) {
        // 从 Session 获取当前供应商ID，查询该供应商的异常
        return Result.success(abnormalService.pageBySupplier(param, abnormalStatus, keyword));
    }

    @GetMapping("/{id}")
    @Operation(summary = "异常详情")
    public Result<PurchaseOrderAbnormalDTO> detail(@PathVariable Long id) {
        return Result.success(abnormalService.getSupplierDetail(id));
    }

    @GetMapping("/order/{orderId}")
    @Operation(summary = "查询采购单的异常记录")
    public Result<List<PurchaseOrderAbnormalDTO>> getByOrderId(@PathVariable Long orderId) {
        return Result.success(abnormalService.getSupplierByOrderId(orderId));
    }

    @GetMapping("/stats")
    @Operation(summary = "获取异常统计数据（按状态分组）")
    public Result<Object> getStats() {
        return Result.success(abnormalService.getSupplierStats());
    }

    @PostMapping("/{abnormalId}/ai-draft")
    @Operation(summary = "AI 起草异常回复（只起草，不提交、不写业务表）")
    @OperationLog(module = "供应商异常", operationType = "AI草稿", description = "供应商起草异常回复，异常ID: #{#abnormalId}")
    public Result<SupplierAbnormalDraftDTO> aiDraft(@PathVariable Long abnormalId) {
        return Result.success(abnormalService.supplierAiDraft(abnormalId));
    }
}
