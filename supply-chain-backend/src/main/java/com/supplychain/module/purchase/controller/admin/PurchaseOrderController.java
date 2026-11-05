package com.supplychain.module.purchase.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.stp.StpUtil;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.module.purchase.dto.PurchaseOrderAdminDTO;
import com.supplychain.module.purchase.dto.PurchaseOrderFulfillmentDTO;
import com.supplychain.module.purchase.dto.PurchaseOrderStatisticsDTO;
import com.supplychain.module.purchase.entity.PurchaseOrderFulfillment;
import com.supplychain.module.purchase.service.PurchaseOrderService;
import com.supplychain.module.purchase.vo.DirectPurchaseOrderCreateVO;
import com.supplychain.module.purchase.vo.PurchaseOrderCreateVO;
import com.supplychain.module.purchase.vo.PurchaseOrderPreEditVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 采购单管理 Controller
 *
 * @author supply-chain
 * @since 2026-07-02
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/purchase-order")
@SaCheckPermission("purchaseOrder:view")
@Tag(name = "PurchaseOrderController", description = "采购单管理")
@RequiredArgsConstructor
public class PurchaseOrderController {

    /**
     * 采购单服务，负责下单、查询、履约进度、异常标记与统计
     */
    private final PurchaseOrderService purchaseOrderService;

    @PostMapping("/create")
    @SaCheckPermission("purchaseOrder:create")
    @Operation(summary = "择优下单")
    @OperationLog(module = "采购管理", operationType = "下单", description = "择优下单，询价单ID: #{#vo.inquiryId}")
    public Result<Void> create(@Valid @RequestBody PurchaseOrderCreateVO vo) {
        Long inquiryId = vo.getInquiryId();
        if (inquiryId == null) {
            throw new IllegalArgumentException("询价单ID不能为空");
        }
        // 携带采购价时相当于执行定标改价，需要额外的询价动作权限
        if (vo.getPriceUpdates() != null && !vo.getPriceUpdates().isEmpty()) {
            StpUtil.checkPermission("inquiry:award");
        }

        log.info("[自动择优下单] 询价单ID: {}", inquiryId);
        purchaseOrderService.autoCreateFromWonQuotes(vo);
        log.info("[自动择优下单] 完成");
        return Result.success();
    }

    @GetMapping("/list")
    @Operation(summary = "采购单列表")
    public Result<PageResult<PurchaseOrderAdminDTO>> list(@Valid PageParam param,
                                                          @RequestParam(required = false) String status,
                                                          @RequestParam(required = false) String statuses,
                                                          @RequestParam(required = false) String keyword,
                                                          @RequestParam(required = false) Boolean includeCompleted,
                                                          @RequestParam(required = false) String createTimeStart,
                                                          @RequestParam(required = false) String createTimeEnd) {
        return Result.success(purchaseOrderService.page(param, status, statuses, keyword, includeCompleted, createTimeStart, createTimeEnd));
    }

    @GetMapping("/{id}")
    @Operation(summary = "采购单详情")
    public Result<PurchaseOrderAdminDTO> detail(@PathVariable Long id) {
        return Result.success(purchaseOrderService.getById(id));
    }

    @GetMapping("/fulfillment-dashboard")
    @Operation(summary = "履约看板")
    public Result<List<PurchaseOrderAdminDTO>> fulfillmentDashboard() {
        log.info("[履约看板查询] 开始查询");
        List<PurchaseOrderAdminDTO> orders = purchaseOrderService.getFulfillmentDashboard();
        log.info("[履约看板查询] 查询完成，订单数: {}", orders.size());
        return Result.success(orders);
    }

    @GetMapping("/{id}/fulfillment-progress")
    @Operation(summary = "履约进度")
    public Result<List<PurchaseOrderFulfillmentDTO>> fulfillmentProgress(@PathVariable Long id) {
        return Result.success(purchaseOrderService.getFulfillmentProgress(id));
    }

    @PostMapping("/{id}/mark-abnormal")
    @SaCheckPermission("purchaseOrder:abnormal:handle")
    @Operation(summary = "异常标记")
    @OperationLog(module = "采购管理", operationType = "异常标记", description = "采购单异常标记，订单ID: #{#id}")
    public Result<Void> markAbnormal(@PathVariable Long id,
                                     @RequestBody Map<String, Object> params) {
        String type = (String) params.get("type");
        String description = (String) params.get("description");
        String action = (String) params.getOrDefault("action", "");
        purchaseOrderService.markAbnormal(id, type, description, action);
        return Result.success();
    }

    @GetMapping("/statistics")
    @Operation(summary = "采购单统计")
    public Result<PurchaseOrderStatisticsDTO> statistics() {
        log.info("[采购单统计查询] 开始查询");
        PurchaseOrderStatisticsDTO statistics = purchaseOrderService.getStatistics();
        log.info("[采购单统计查询] 查询完成");
        return Result.success(statistics);
    }

    @PostMapping("/pre-edit-update")
    @SaCheckPermission("purchaseOrder:edit")
    @Operation(summary = "预编辑更新采购单")
    @OperationLog(module = "采购管理", operationType = "修改", description = "预编辑更新采购单，订单ID: #{#vo.orderId}")
    public Result<Void> preEditUpdate(@Valid @RequestBody PurchaseOrderPreEditVO vo) {
        log.info("[采购单预编辑] 收到更新请求，订单ID: {}", vo.getOrderId());
        purchaseOrderService.preEditUpdate(vo);
        log.info("[采购单预编辑] 更新成功，订单ID: {}", vo.getOrderId());
        return Result.success();
    }

    @PostMapping("/create-from-direct-inquiry")
    @SaCheckPermission("purchaseOrder:create")
    @Operation(summary = "直接询价模式生成采购单")
    @OperationLog(module = "采购管理", operationType = "下单", description = "直接询价下单，询价单ID: #{#vo.inquiryId}")
    public Result<Void> createFromDirectInquiry(@Valid @RequestBody DirectPurchaseOrderCreateVO vo) {
        // 携带采购价时相当于执行定标改价，需要额外的询价动作权限
        if (vo.getPriceUpdates() != null && !vo.getPriceUpdates().isEmpty()) {
            StpUtil.checkPermission("inquiry:award");
        }
        purchaseOrderService.createFromDirectInquiry(vo);
        return Result.success();
    }
}
