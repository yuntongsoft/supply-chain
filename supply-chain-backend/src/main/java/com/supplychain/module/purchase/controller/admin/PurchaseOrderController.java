package com.supplychain.module.purchase.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.stp.StpUtil;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.module.purchase.dto.AiPurchaseDraftDTO;
import com.supplychain.module.purchase.dto.ApprovalRiskDTO;
import com.supplychain.module.purchase.dto.ManualPurchaseCandidateDTO;
import com.supplychain.module.purchase.dto.ManualPurchaseRequestDTO;
import com.supplychain.module.purchase.dto.PurchaseOrderAdminDTO;
import com.supplychain.module.purchase.dto.PurchaseOrderFulfillmentDTO;
import com.supplychain.module.purchase.dto.PurchaseOrderStatisticsDTO;
import com.supplychain.module.purchase.service.PurchaseOrderService;
import com.supplychain.module.purchase.support.AiPurchaseDraftSupport;
import com.supplychain.module.purchase.support.ApprovalRiskSupport;
import com.supplychain.module.purchase.vo.DirectPurchaseOrderCreateVO;
import com.supplychain.module.purchase.vo.ManualPurchaseOrderVO;
import com.supplychain.module.purchase.vo.PurchaseOrderAuditVO;
import com.supplychain.module.purchase.vo.PurchaseOrderCreateVO;
import com.supplychain.module.purchase.vo.PurchaseOrderPreEditVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;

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
     * 采购单服务，负责下单、查询、履约进度与统计
     */
    private final PurchaseOrderService purchaseOrderService;
    private final AiPurchaseDraftSupport aiPurchaseDraftSupport;
    private final ApprovalRiskSupport approvalRiskSupport;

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
                                                          @RequestParam(required = false) String createTimeStart,
                                                          @RequestParam(required = false) String createTimeEnd,
                                                          @RequestParam(required = false) Long supplierId) {
        return Result.success(purchaseOrderService.page(param, status, statuses, keyword, createTimeStart, createTimeEnd, supplierId));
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

    /**
     * 草稿由建单后的串联任务生成，这里只回查最近一条，不产生调用也不落 ai_task_log，所以可以是 GET。
     */
    @GetMapping("/{id}/ai-draft")
    @Operation(summary = "回查最近一次采购单草稿建议")
    public Result<AiPurchaseDraftDTO> aiDraft(@PathVariable Long id) {
        return Result.success(aiPurchaseDraftSupport.latest(id));
    }

    /**
     * 详情里的风险提示：超历史、重复下单、库存覆盖不足由服务端规则算出，打开详情就核对一次；
     * aiSummary=true 才追加一句模型摘要。这里不改采购单，只落 ai_task_log，所以用 POST
     */
    @PostMapping("/{id}/risk-summary")
    @OperationLog(module = "采购管理", operationType = "风险摘要", description = "生成采购单风险摘要，采购单ID: #{#id}")
    public Result<ApprovalRiskDTO> riskSummary(@PathVariable Long id,
                                              @RequestParam(defaultValue = "false") boolean aiSummary) {
        // 规则信号是详情的一部分，读权限就够；追加摘要会消耗模型额度并落一条调用记录，
        // 按改单档收口，与「直接询价带采购价相当于定标改价要另验询价权限」同一套条件校验
        if (aiSummary) {
            StpUtil.checkPermission("purchaseOrder:edit");
        }
        return Result.success(approvalRiskSupport.orderRisk(id, aiSummary));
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

    @GetMapping("/manual-requests")
    @Operation(summary = "可直接采购的要货单：仍有未询价且有剩余需求的单")
    public Result<List<ManualPurchaseRequestDTO>> manualRequests() {
        return Result.success(purchaseOrderService.manualRequests());
    }

    @GetMapping("/manual-candidates")
    @Operation(summary = "直接采购候选商品：按要货单带出该供应商可供且有剩余的需求")
    public Result<List<ManualPurchaseCandidateDTO>> manualCandidates(@RequestParam(required = false) List<Long> requestIds,
                                                                    @RequestParam Long supplierId,
                                                                    @RequestParam(required = false) Long orderId) {
        return Result.success(purchaseOrderService.manualCandidates(requestIds, supplierId, orderId));
    }

    @GetMapping("/manual/{id}/rows")
    @Operation(summary = "待审核直接采购单的编辑回显：本单已占的行连同占用的余量一起返回")
    public Result<List<ManualPurchaseCandidateDTO>> manualRows(@PathVariable Long id) {
        return Result.success(purchaseOrderService.manualOrderRows(id));
    }

    @PostMapping("/manual")
    @SaCheckPermission("purchaseOrder:create")
    @Operation(summary = "总部直接采购新建采购单（落在待审核）")
    @OperationLog(module = "采购管理", operationType = "下单", description = "直接采购建单，供应商ID: #{#vo.supplierId}")
    public Result<Long> manualCreate(@Valid @RequestBody ManualPurchaseOrderVO vo) {
        return Result.success(purchaseOrderService.manualCreate(vo));
    }

    @PutMapping("/manual/{id}")
    @SaCheckPermission("purchaseOrder:edit")
    @Operation(summary = "编辑待审核的直接采购单：重新占用需求数量并整单替换明细")
    @OperationLog(module = "采购管理", operationType = "修改", description = "编辑待审核采购单，订单ID: #{#id}")
    public Result<Void> manualUpdate(@PathVariable Long id, @Valid @RequestBody ManualPurchaseOrderVO vo) {
        purchaseOrderService.manualUpdate(id, vo);
        return Result.success();
    }

    @PostMapping("/{id}/audit")
    @SaCheckPermission("purchaseOrder:audit")
    @Operation(summary = "审核直接采购单")
    @OperationLog(module = "采购管理", operationType = "审核", description = "审核采购单，订单ID: #{#id}")
    public Result<Void> audit(@PathVariable Long id, @Valid @RequestBody PurchaseOrderAuditVO vo) {
        purchaseOrderService.manualAudit(id, vo);
        return Result.success();
    }

    @PostMapping("/{id}/void")
    @SaCheckPermission("purchaseOrder:void")
    @Operation(summary = "作废未发货的直接采购单")
    @OperationLog(module = "采购管理", operationType = "作废", description = "作废采购单，订单ID: #{#id}")
    public Result<Void> voidOrder(@PathVariable Long id) {
        purchaseOrderService.manualVoid(id);
        return Result.success();
    }
}
