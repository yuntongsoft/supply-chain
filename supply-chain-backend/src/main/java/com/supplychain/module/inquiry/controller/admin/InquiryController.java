package com.supplychain.module.inquiry.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.module.inquiry.dto.InquiryOrderDetailDTO;
import com.supplychain.module.inquiry.dto.InquiryStatisticsDTO;
import com.supplychain.module.inquiry.dto.ProductPriceHistoryDTO;
import com.supplychain.module.inquiry.dto.QuoteComparisonReportDTO;
import com.supplychain.module.inquiry.dto.QuoteDTO;
import com.supplychain.module.inquiry.entity.Quote;
import com.supplychain.module.inquiry.service.InquiryOrderService;
import com.supplychain.module.inquiry.vo.DirectInquiryCreateVO;
import com.supplychain.module.inquiry.vo.InquiryAutoCreateVO;
import com.supplychain.module.inquiry.vo.InquiryManualCreateVO;
import com.supplychain.module.inquiry.vo.InquirySupplierAdjustVO;
import com.supplychain.module.inquiry.vo.ManualQuoteItemPriceVO;
import com.supplychain.module.inquiry.vo.QuoteItemPriceUpdateVO;
import com.supplychain.module.inquiry.vo.QuoteItemStoreAllocationVO;
import com.supplychain.module.inquiry.vo.QuoteItemSupplyUpdateVO;
import com.supplychain.module.inquiry.vo.QuoteSelectVO;
import com.supplychain.module.purchase.entity.DemandAggregateItem;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 询价管理 Controller
 *
 * @author supply-chain
 * @since 2026-07-06
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/inquiry")
@SaCheckPermission("inquiry:view")
@Tag(name = "InquiryController", description = "询价管理")
@RequiredArgsConstructor
public class InquiryController {

    /** 询价单业务服务 */
    private final InquiryOrderService inquiryOrderService;

    @PostMapping("/auto-create")
    @SaCheckPermission("inquiry:create")
    @Operation(summary = "自动创建询价单")
    @OperationLog(module = "询价管理", operationType = "新增", description = "自动创建询价单")
    public Result<Void> autoCreate(@Valid @RequestBody InquiryAutoCreateVO vo) {
        LocalDateTime deadline = parseDeadline(vo.getDeadline());
        
        // 如果有productIds，使用商品维度创建询价
        if (vo.getProductIds() != null && !vo.getProductIds().isEmpty()) {
            inquiryOrderService.autoCreateByProducts(vo.getProductIds(), deadline, vo.getValidDays(), vo.getSupplyRequirement());
        } else {
            throw new BusinessException("INVALID_PRODUCT_IDS", "无效的商品ID列表");
        }
        return Result.success();
    }

    @PostMapping("/manual-create")
    @SaCheckPermission("inquiry:create")
    @Operation(summary = "手动创建询价单")
    @OperationLog(module = "询价管理", operationType = "新增", description = "手动创建询价单")
    public Result<Void> manualCreate(@Valid @RequestBody InquiryManualCreateVO vo) {
        LocalDateTime deadline = parseDeadline(vo.getDeadline());
        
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

    @PostMapping("/{id}/evaluate")
    @Operation(summary = "进入评标")
    public Result<Void> startEvaluation(@PathVariable Long id) {
        inquiryOrderService.startEvaluation(id);
        return Result.success();
    }

    @PostMapping("/{id}/supplier-adjust")
    @SaCheckPermission("inquiry:award")
    @Operation(summary = "调整供应商")
    public Result<Void> supplierAdjust(@PathVariable Long id,
                                       @Valid @RequestBody InquirySupplierAdjustVO vo) {
        inquiryOrderService.updateRemark(id, vo.getRemark());
        return Result.success();
    }

    @PostMapping("/{id}/close")
    @SaCheckPermission("inquiry:award")
    @Operation(summary = "关闭询价单")
    public Result<Void> close(@PathVariable Long id) {
        inquiryOrderService.closeInquiry(id);
        return Result.success();
    }

    @PostMapping("/quote/select")
    @SaCheckPermission("inquiry:award")
    @Operation(summary = "选中报价（标记为已中标）")
    public Result<Void> selectQuote(@Valid @RequestBody QuoteSelectVO vo) {
        inquiryOrderService.selectQuote(vo.getQuoteId(), vo.getProductId(), vo.getPurchaseQuantity());
        return Result.success();
    }

    @PostMapping("/quote/cancel-selection")
    @SaCheckPermission("inquiry:award")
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
    @SaCheckPermission("inquiry:award")
    @Operation(summary = "更新报价明细的门店分配（评标时使用）")
    public Result<Void> updateQuoteItemStoreAllocation(@Valid @RequestBody QuoteItemStoreAllocationVO vo) {
        inquiryOrderService.updateQuoteItemStoreAllocation(vo);
        log.info("[评标] 更新报价明细 {} 的门店分配", vo.getQuoteItemId());
        return Result.success();
    }

    @PostMapping("/quote-item/auto-allocate-stores")
    @SaCheckPermission("inquiry:award")
    @Operation(summary = "自动分配门店需求（按中标数量比例）")
    public Result<List<QuoteItemStoreAllocationVO.StoreAllocation>> autoAllocateStores(
            @RequestParam Long quoteItemId) {
        List<QuoteItemStoreAllocationVO.StoreAllocation> allocations = 
                inquiryOrderService.autoAllocateStores(quoteItemId);
        return Result.success(allocations);
    }

    @PostMapping("/direct-create")
    @SaCheckPermission("inquiry:create")
    @Operation(summary = "直接发起供应商询价（不依赖门店要货汇总）")
    @OperationLog(module = "询价管理", operationType = "新增", description = "直接发起供应商询价")
    public Result<Void> directCreate(@Valid @RequestBody DirectInquiryCreateVO vo) {
        LocalDateTime deadline = parseDeadline(vo.getDeadline());
        inquiryOrderService.directCreate(vo.getProductIds(), vo.getProductQuantities(), vo.getSupplierIds(), deadline,
                vo.getValidDays(), vo.getSupplyRequirement());
        return Result.success();
    }

    @GetMapping("/demand-items")
    @Operation(summary = "查询商品要货汇总明细（评标按门店分配）")
    public Result<List<DemandAggregateItem>> demandItems(@RequestParam Long quoteItemId,
                                                         @RequestParam(required = false) String startDate,
                                                         @RequestParam(required = false) String endDate) {
        return Result.success(inquiryOrderService.getDemandItemsForAllocation(quoteItemId, startDate, endDate));
    }

    @PostMapping("/update-purchase-price")
    @SaCheckPermission("inquiry:award")
    @Operation(summary = "批量更新报价明细采购价")
    public Result<Void> updatePurchasePrice(@Valid @RequestBody QuoteItemPriceUpdateVO vo) {
        Map<Long, BigDecimal> prices = new LinkedHashMap<>();
        for (QuoteItemPriceUpdateVO.Item item : vo.getItems()) {
            prices.put(item.getQuoteItemId(), item.getPurchasePrice());
        }
        inquiryOrderService.updateQuoteItemPurchasePrices(prices);
        return Result.success();
    }

    @PostMapping("/update-actual-supply-quantity")
    @SaCheckPermission("inquiry:award")
    @Operation(summary = "批量更新报价明细实际供货量")
    public Result<Void> updateActualSupplyQuantity(@Valid @RequestBody QuoteItemSupplyUpdateVO vo) {
        Map<Long, BigDecimal> quantities = new LinkedHashMap<>();
        for (QuoteItemSupplyUpdateVO.Item item : vo.getItems()) {
            quantities.put(item.getQuoteItemId(), item.getActualSupplyQuantity());
        }
        inquiryOrderService.updateQuoteItemActualSupplyQuantities(quantities);
        return Result.success();
    }

    @PostMapping("/manual-set-quote-item-price")
    @SaCheckPermission("inquiry:award")
    @Operation(summary = "采购员设定采购价和实际供货量")
    public Result<Void> manualSetQuoteItemPrice(@Valid @RequestBody ManualQuoteItemPriceVO vo) {
        inquiryOrderService.manualSetQuoteItemPrice(vo.getInquiryId(), vo.getSupplierId(), vo.getProductId(),
                vo.getUnitPrice(), vo.getActualSupplyQuantity());
        return Result.success();
    }

    @GetMapping("/{id}/comparison-report")
    @Operation(summary = "多维比价报告")
    public Result<QuoteComparisonReportDTO> comparisonReport(@PathVariable Long id) {
        return Result.success(inquiryOrderService.getQuoteComparisonReport(id));
    }

    @GetMapping("/product-price-history")
    @Operation(summary = "商品历史价格参考")
    public Result<ProductPriceHistoryDTO> productPriceHistory(@RequestParam Long productId,
                                                              @RequestParam(defaultValue = "1") int page,
                                                              @RequestParam(defaultValue = "10") int size) {
        return Result.success(inquiryOrderService.getProductPriceHistory(productId, page, size));
    }

    private LocalDateTime parseDeadline(String deadline) {
        try {
            return LocalDateTime.parse(deadline, DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        } catch (DateTimeParseException e) {
            throw new BusinessException("询价截止时间格式不正确");
        }
    }
}
