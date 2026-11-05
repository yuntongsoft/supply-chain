package com.supplychain.module.purchase.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.module.purchase.dto.AggregateProductDTO;
import com.supplychain.module.purchase.vo.PurchaseRequestQueryVO;
import com.supplychain.module.purchase.vo.ImportAggregateResultVO;
import com.supplychain.module.purchase.entity.DemandAggregateItem;
import com.supplychain.module.purchase.entity.PurchaseRequest;
import com.supplychain.module.purchase.entity.PurchaseRequestReviewLog;
import com.supplychain.module.purchase.service.PurchaseRequestService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 要货单审核管理 Controller
 *
 * @author supply-chain
 * @since 2026-07-01
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/purchase-request")
@SaCheckPermission("purchaseRequest:view")
@Tag(name = "PurchaseRequestController", description = "要货单审核管理")
@RequiredArgsConstructor
public class PurchaseRequestController {

    /**
     * 要货单服务，负责审核、详情查询、需求汇总与导入
     */
    private final PurchaseRequestService purchaseRequestService;

    @GetMapping("/pending")
    @Operation(summary = "待审要货单列表")
    public Result<PageResult<PurchaseRequest>> pending(@Valid PageParam param,
                                                       @ModelAttribute PurchaseRequestQueryVO queryVO) {
        log.info("[待审要货单列表查询] 开始查询，参数: pageNum={}, pageSize={}, queryVO={}",
                param.getPageNum(), param.getPageSize(), queryVO);
        
        PageResult<PurchaseRequest> result = purchaseRequestService.page(param, queryVO);
        
        log.info("[待审要货单列表查询] 查询完成，总数: {}, 当前页记录数: {}", result.getTotal(), result.getRecords().size());
        return Result.success(result);
    }

    @GetMapping("/{id}")
    @Operation(summary = "要货单详情")
    public Result<PurchaseRequest> detail(@PathVariable Long id) {
        log.info("[要货单详情查询] 开始查询，ID: {}", id);
        
        PurchaseRequest request = purchaseRequestService.getById(id);
        
        log.info("[要货单详情查询] 查询完成，要货单号: {}", request.getRequestNo());
        return Result.success(request);
    }

    @PostMapping("/review")
    @SaCheckPermission("purchaseRequest:audit")
    @Operation(summary = "单条审核")
    @OperationLog(module = "要货审核", operationType = "审核", description = "审核要货单")
    public Result<Void> review(@RequestBody Map<String, Object> params) {
        log.info("[要货单单条审核] 开始处理，参数: {}", params);
        
        Long id = Long.valueOf(params.get("id").toString());
        String result;
        String rejectReason = "";

        if (params.containsKey("approved")) {
            boolean approved = Boolean.parseBoolean(params.get("approved").toString());
            result = approved ? "pass" : "reject";
            rejectReason = (String) params.getOrDefault("remark", "");
        } else {
            result = (String) params.get("result");
            rejectReason = (String) params.getOrDefault("rejectReason", "");
        }

        purchaseRequestService.review(id, result, rejectReason);
        
        log.info("[要货单单条审核] 处理完成，ID: {}, 结果: {}", id, result);
        return Result.success();
    }

    @PostMapping("/batch-review")
    @SaCheckPermission("purchaseRequest:audit")
    @Operation(summary = "批量审核")
    @OperationLog(module = "要货审核", operationType = "审核", description = "批量审核要货单")
    public Result<Void> batchReview(@RequestBody Map<String, Object> params) {
        log.info("[要货单批量审核] 开始处理，参数: {}", params);
        
        String result;
        String rejectReason = "";

        if (params.containsKey("approved")) {
            boolean approved = Boolean.parseBoolean(params.get("approved").toString());
            result = approved ? "pass" : "reject";
            rejectReason = (String) params.getOrDefault("remark", "");
        } else {
            result = (String) params.get("result");
            rejectReason = (String) params.getOrDefault("rejectReason", "");
        }

        @SuppressWarnings("unchecked")
        List<Long> ids = ((List<Integer>) params.get("ids")).stream().map(Long::valueOf).toList();

        purchaseRequestService.batchReview(ids, result, rejectReason);
        
        log.info("[要货单批量审核] 处理完成，数量: {}, 结果: {}", ids.size(), result);
        return Result.success();
    }

    @GetMapping("/aggregate")
    @Operation(summary = "智能需求汇总")
    public Result<List<DemandAggregateItem>> aggregate() {
        log.info("[智能需求汇总] 开始查询");
        
        List<DemandAggregateItem> items = purchaseRequestService.getAggregate();
        
        log.info("[智能需求汇总] 查询完成，商品种类数: {}", items.size());
        return Result.success(items);
    }

    @GetMapping("/aggregate-product-list")
    @Operation(summary = "需求汇总商品列表")
    public Result<PageResult<AggregateProductDTO>> aggregateProductList(
            @RequestParam(defaultValue = "1") Integer pageNum,
            @RequestParam(defaultValue = "10") Integer pageSize,
            @RequestParam(required = false) String productName,
            @RequestParam(required = false) String inquiryStatus) {
        log.info("[需求汇总商品列表查询] 开始查询，页码: {}, 每页数量: {}, 商品名称: {}, 询价状态: {}", 
                pageNum, pageSize, productName, inquiryStatus);
        
        PageParam param = new PageParam();
        param.setPageNum(pageNum);
        param.setPageSize(pageSize);
        
        PageResult<AggregateProductDTO> result = purchaseRequestService.getAggregateProductList(param, productName, inquiryStatus);
        
        log.info("[需求汇总商品列表查询] 查询完成，商品数: {}", result.getTotal());
        return Result.success(result);
    }

    @PostMapping("/import-aggregate")
    @SaCheckPermission("purchaseRequest:import")
    @Operation(summary = "导入要货明细Excel生成需求汇总")
    @OperationLog(module = "要货审核", operationType = "导入汇总", description = "导入要货明细Excel")
    public Result<ImportAggregateResultVO> importAggregate(@RequestParam("file") MultipartFile file) {
        log.info("[要货导入] 开始导入，文件名: {}", file.getOriginalFilename());
        ImportAggregateResultVO result = purchaseRequestService.importDemandAggregate(file);
        log.info("[要货导入] 导入结束，成功: {}, 导入明细数: {}", result.isSuccess(), result.getImportedRows());
        return Result.success(result);
    }

    @GetMapping("/review-log")
    @Operation(summary = "审核日志")
    public Result<List<PurchaseRequestReviewLog>> reviewLog(@RequestParam(required = false) Long requestId) {
        log.info("[审核日志查询] 开始查询，要货单ID: {}", requestId);
        
        List<PurchaseRequestReviewLog> logs = purchaseRequestService.getReviewLogs(requestId);
        
        log.info("[审核日志查询] 查询完成，日志数: {}", logs.size());
        return Result.success(logs);
    }
}
