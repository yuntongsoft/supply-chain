package com.supplychain.module.inquiry.controller.admin;

import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.module.inquiry.dto.InquiryOrderDetailDTO;
import com.supplychain.module.inquiry.dto.InquiryStatisticsDTO;
import com.supplychain.module.inquiry.dto.QuoteDTO;
import com.supplychain.module.inquiry.entity.Quote;
import com.supplychain.module.inquiry.service.InquiryOrderService;
import com.supplychain.module.inquiry.vo.InquiryAutoCreateVO;
import com.supplychain.module.inquiry.vo.InquiryManualCreateVO;
import com.supplychain.module.inquiry.vo.InquirySupplierAdjustVO;
import com.supplychain.module.inquiry.vo.QuoteItemStoreAllocationVO;
import com.supplychain.module.inquiry.vo.QuoteSelectVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 询价管理 Controller
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/inquiry")
@Tag(name = "InquiryController", description = "询价管理")
@RequiredArgsConstructor
public class InquiryController {

    private final InquiryOrderService inquiryOrderService;

    @PostMapping("/auto-create")
    @Operation(summary = "自动创建询价单")
    @OperationLog(module = "询价管理", operationType = "新增", description = "自动创建询价单")
    public Result<Void> autoCreate(@Valid @RequestBody InquiryAutoCreateVO vo) {
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
        LocalDateTime deadline = LocalDateTime.parse(vo.getDeadline(), formatter);
        
        // 如果有productIds，使用商品维度创建询价
        if (vo.getProductIds() != null && !vo.getProductIds().isEmpty()) {
            inquiryOrderService.autoCreateByProducts(vo.getProductIds(), deadline, vo.getValidDays(), vo.getSupplyRequirement());
        } else {
            throw new BusinessException("INVALID_PRODUCT_IDS", "无效的商品ID列表");
        }
        return Result.success();
    }

    @PostMapping("/manual-create")
    @Operation(summary = "手动创建询价单")
    @OperationLog(module = "询价管理", operationType = "新增", description = "手动创建询价单")
    public Result<Void> manualCreate(@Valid @RequestBody InquiryManualCreateVO vo) {
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
        LocalDateTime deadline = LocalDateTime.parse(vo.getDeadline(), formatter);
        
        // 如果有productIds，使用商品维度创建询价
        if (vo.getProductIds() != null && !vo.getProductIds().isEmpty()) {
            inquiryOrderService.manualCreateByProducts(vo.getProductIds(), vo.getSupplierIds(), deadline, vo.getValidDays(), vo.getSupplyRequirement());
        } else {
            throw new BusinessException("INVALID_PRODUCT_IDS", "无效的商品ID列表");
        }
        return Result.success();
    }

    @GetMapping("/list")
    @Operation(summary = "询价单列表")
    public Result<PageResult<InquiryOrderDetailDTO>> list(@Valid PageParam param,
                                                 @RequestParam(required = false) String status,
                                                 @RequestParam(required = false) String inquiryNo,
                                                 @RequestParam(required = false) String deadlineStart,
                                                 @RequestParam(required = false) String deadlineEnd) {
        return Result.success(inquiryOrderService.page(param, status, inquiryNo, deadlineStart, deadlineEnd));
    }

    @GetMapping("/{id}")
    @Operation(summary = "询价单详情")
    public Result<InquiryOrderDetailDTO> detail(@PathVariable Long id) {
        return Result.success(inquiryOrderService.getDetailWithItems(id));
    }

    @GetMapping("/{id}/quote-comparison")
    @Operation(summary = "报价对比")
    public Result<List<QuoteDTO>> quoteComparison(@PathVariable Long id) {
        return Result.success(inquiryOrderService.getQuoteComparison(id));
    }

    @PostMapping("/{id}/supplier-adjust")
    @Operation(summary = "调整供应商")
    public Result<Void> supplierAdjust(@PathVariable Long id,
                                       @Valid @RequestBody InquirySupplierAdjustVO vo) {
        inquiryOrderService.updateRemark(id, vo.getRemark());
        return Result.success();
    }

    @PostMapping("/{id}/close")
    @Operation(summary = "关闭询价单")
    public Result<Void> close(@PathVariable Long id) {
        inquiryOrderService.closeInquiry(id);
        return Result.success();
    }

    @PostMapping("/quote/select")
    @Operation(summary = "选中报价（标记为已中标）")
    public Result<Void> selectQuote(@Valid @RequestBody QuoteSelectVO vo) {
        inquiryOrderService.selectQuote(vo.getQuoteId(), vo.getProductId(), vo.getPurchaseQuantity());
        return Result.success();
    }

    @PostMapping("/quote/cancel-selection")
    @Operation(summary = "取消报价选中（取消中标状态）")
    public Result<Void> cancelQuoteSelection(@Valid @RequestBody QuoteSelectVO vo) {
        inquiryOrderService.cancelQuoteSelection(vo.getQuoteId(), vo.getProductId());
        return Result.success();
    }

    @GetMapping("/statistics")
    @Operation(summary = "询价单统计")
    public Result<InquiryStatisticsDTO> statistics() {
        return Result.success(inquiryOrderService.getStatistics());
    }

    @PostMapping("/quote-item/update-store-allocation")
    @Operation(summary = "⭐ 更新报价明细的门店分配（评标时使用）")
    public Result<Void> updateQuoteItemStoreAllocation(@Valid @RequestBody QuoteItemStoreAllocationVO vo) {
        inquiryOrderService.updateQuoteItemStoreAllocation(vo);
        log.info("[评标] 更新报价明细 {} 的门店分配", vo.getQuoteItemId());
        return Result.success();
    }

    @PostMapping("/quote-item/auto-allocate-stores")
    @Operation(summary = "⭐ 自动分配门店需求（按中标数量比例）")
    public Result<List<QuoteItemStoreAllocationVO.StoreAllocation>> autoAllocateStores(
            @RequestParam Long quoteItemId) {
        List<QuoteItemStoreAllocationVO.StoreAllocation> allocations = 
                inquiryOrderService.autoAllocateStores(quoteItemId);
        return Result.success(allocations);
    }
}
