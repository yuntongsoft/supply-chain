package com.supplychain.module.purchase.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.module.purchase.dto.AiAbnormalDraftDTO;
import com.supplychain.module.purchase.dto.PurchaseOrderAbnormalDTO;
import com.supplychain.module.purchase.service.PurchaseOrderAbnormalService;
import com.supplychain.module.purchase.support.AiAbnormalDraftSupport;
import com.supplychain.module.purchase.vo.AdminAbnormalHandleVO;
import com.supplychain.module.purchase.vo.StoreAbnormalSubmitVO;
import com.supplychain.module.purchase.vo.SupplierAbnormalResponseVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 管理端 - 采购单异常管理 Controller
 *
 * @author supply-chain
 * @since 2026-07-03
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/purchase-order-abnormal")
@SaCheckPermission("purchaseOrder:abnormal:view")
@Tag(name = "AdminPurchaseOrderAbnormalController", description = "管理端-采购单异常管理")
@RequiredArgsConstructor
public class AdminPurchaseOrderAbnormalController {

    /**
     * 采购单异常服务，提供异常标记、处理、分页查询与统计
     */
    private final PurchaseOrderAbnormalService abnormalService;
    /**
     * 异常处理草稿：只起草不写库，生成一次模型调用记一行 ai_task_log，所以是 POST
     */
    private final AiAbnormalDraftSupport aiAbnormalDraftSupport;

    @PostMapping("/mark/{orderId}")
    @SaCheckPermission("purchaseOrder:abnormal:handle")
    @Operation(summary = "管理员标记异常（通知门店+供应商）")
    @OperationLog(module = "异常管理", operationType = "异常标记", description = "管理员标记异常，订单ID: #{#orderId}")
    public Result<Void> adminMarkAbnormal(@PathVariable Long orderId,
                                          @Valid @RequestBody StoreAbnormalSubmitVO vo) {
        abnormalService.adminMarkAbnormal(orderId, vo);
        return Result.success();
    }

    @PostMapping("/handle/{abnormalId}")
    @SaCheckPermission("purchaseOrder:abnormal:handle")
    @Operation(summary = "管理员处理异常")
    @OperationLog(module = "异常管理", operationType = "处理", description = "管理员处理异常，异常ID: #{#abnormalId}")
    public Result<Void> adminHandle(@PathVariable Long abnormalId,
                                    @Valid @RequestBody AdminAbnormalHandleVO vo) {
        abnormalService.adminHandleAbnormal(abnormalId, vo);
        return Result.success();
    }

    @PostMapping("/close/{abnormalId}")
    @SaCheckPermission("purchaseOrder:abnormal:handle")
    @Operation(summary = "管理员关闭异常工单")
    @OperationLog(module = "异常管理", operationType = "关闭", description = "管理员关闭异常，异常ID: #{#abnormalId}")
    public Result<Void> close(@PathVariable Long abnormalId,
                              @RequestParam(required = false) String reason) {
        abnormalService.closeAbnormal(abnormalId, reason);
        return Result.success();
    }

    @GetMapping("/page")
    @Operation(summary = "异常列表分页查询")
    public Result<PageResult<PurchaseOrderAbnormalDTO>> page(@Valid PageParam param,
                                                             @RequestParam(required = false) Integer abnormalStatus,
                                                             @RequestParam(required = false) String keyword) {
        return Result.success(abnormalService.page(param, abnormalStatus, keyword));
    }

    @GetMapping("/{id}")
    @Operation(summary = "异常详情")
    public Result<PurchaseOrderAbnormalDTO> detail(@PathVariable Long id) {
        return Result.success(abnormalService.getById(id));
    }

    @GetMapping("/order/{orderId}")
    @Operation(summary = "查询采购单的异常记录")
    public Result<List<PurchaseOrderAbnormalDTO>> getByOrderId(@PathVariable Long orderId) {
        return Result.success(abnormalService.getByOrderId(orderId));
    }

    @GetMapping("/statistics")
    @Operation(summary = "获取异常统计数据")
    public Result<Object> statistics() {
        return Result.success(abnormalService.getAdminStats());
    }

    @PostMapping("/supplier/respond/{abnormalId}")
    @SaCheckPermission("purchaseOrder:abnormal:handle")
    @Operation(summary = "代供应商响应异常")
    @OperationLog(module = "异常管理", operationType = "响应", description = "代供应商响应异常，异常ID: #{#abnormalId}")
    public Result<Void> supplierRespond(@PathVariable Long abnormalId,
                                        @Valid @RequestBody SupplierAbnormalResponseVO vo) {
        abnormalService.supplierRespond(abnormalId, vo);
        return Result.success();
    }

    @PostMapping("/{abnormalId}/ai-draft")
    @SaCheckPermission("purchaseOrder:abnormal:handle")
    @Operation(summary = "生成异常处理草稿（只起草，不发送、不写业务表）")
    @OperationLog(module = "异常管理", operationType = "AI草稿", description = "生成异常处理草稿，异常ID: #{#abnormalId}")
    public Result<AiAbnormalDraftDTO> aiDraft(@PathVariable Long abnormalId) {
        return Result.success(aiAbnormalDraftSupport.generate(abnormalId));
    }

    @GetMapping("/{abnormalId}/ai-draft")
    @Operation(summary = "回查最近一条未处置的异常处理草稿")
    public Result<AiAbnormalDraftDTO> latestAiDraft(@PathVariable Long abnormalId) {
        return Result.success(aiAbnormalDraftSupport.latest(abnormalId));
    }
}
