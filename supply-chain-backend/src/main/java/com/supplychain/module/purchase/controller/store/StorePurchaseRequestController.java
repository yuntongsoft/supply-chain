package com.supplychain.module.purchase.controller.store;

import cn.dev33.satoken.stp.StpUtil;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.product.dto.ProductCategorySimpleDTO;
import com.supplychain.module.product.dto.ProductSimpleDTO;
import com.supplychain.module.purchase.dto.PurchaseRequestDetailDTO;
import com.supplychain.module.purchase.dto.ReplenishmentSuggestionStoreDTO;
import com.supplychain.module.purchase.service.ReplenishmentSuggestionService;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.entity.StoreAccount;
import com.supplychain.module.product.service.ProductCategoryService;
import com.supplychain.module.product.service.ProductService;
import com.supplychain.module.store.service.StorePurchaseRequestService;
import com.supplychain.module.store.vo.StorePurchaseRequestCreateVO;
import com.supplychain.module.store.vo.StorePurchaseRequestQueryVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 门店小程序端 - 要货单管理 Controller
 *
 * @author supply-chain
 * @since 2026-06-30
 */
@Slf4j
@RestController
@RequestMapping("/api/store/purchase-request")
@Tag(name = "StorePurchaseRequestController", description = "门店端要货单管理")
@RequiredArgsConstructor
public class StorePurchaseRequestController {

    /**
     * 门店要货单服务，提供新建、列表、详情与撤回
     */
    private final StorePurchaseRequestService storePurchaseRequestService;
    /**
     * 商品服务，提供门店端选品列表
     */
    private final ProductService productService;
    /**
     * 商品分类服务，提供门店端分类下拉数据
     */
    private final ProductCategoryService productCategoryService;
    /**
     * 补货建议服务，提供门店端「按建议填充」
     */
    private final ReplenishmentSuggestionService replenishmentSuggestionService;

    @PostMapping("/create")
    @Operation(summary = "新建要货单")
    @OperationLog(module = "门店要货", operationType = "新增", description = "门店新建要货单")
    public Result<Void> create(@Valid @RequestBody StorePurchaseRequestCreateVO vo) {
        storePurchaseRequestService.create(vo);
        log.info("门店新建要货单成功");
        return Result.success();
    }

    @GetMapping("/list")
    @Operation(summary = "要货单列表")
    public Result<PageResult<PurchaseRequestDetailDTO>> list(@Valid StorePurchaseRequestQueryVO queryVO) {
        PageParam param = new PageParam();
        param.setPageNum(queryVO.getPageNum());
        param.setPageSize(queryVO.getPageSize());
        return Result.success(storePurchaseRequestService.getList(param, queryVO.getStatus(), 
                queryVO.getKeyword(), queryVO.getStartTime(), queryVO.getEndTime(), queryVO.getRejectedUnread()));
    }

    @GetMapping("/category-list")
    @Operation(summary = "获取商品分类列表")
    public Result<List<ProductCategorySimpleDTO>> categoryList() {
        return Result.success(productCategoryService.getCategoryList());
    }

    @GetMapping("/suggestion-list")
    @Operation(summary = "补货建议列表（按建议填充）")
    public Result<List<ReplenishmentSuggestionStoreDTO>> suggestionList() {
        return Result.success(replenishmentSuggestionService.listForStore(currentStoreId()));
    }

    @GetMapping("/product-list")
    @Operation(summary = "获取商品列表")
    public Result<List<ProductSimpleDTO>> productList(@RequestParam(required = false) Long categoryId,
                                                         @RequestParam(required = false) String keyword) {
        return Result.success(productService.getProductListForStore(categoryId, keyword));
    }

    @GetMapping("/{id}")
    @Operation(summary = "要货单详情")
    public Result<PurchaseRequestDetailDTO> detail(@PathVariable Long id) {
        return Result.success(storePurchaseRequestService.getDetail(id));
    }

    @GetMapping("/info")
    @Operation(summary = "获取当前门店信息")
    public Result<Store> info() {
        Store store = (Store) StpUtil.getTokenSession().get("store");
        if (store == null) {
            return Result.error(400, "获取门店信息失败");
        }
        return Result.success(store);
    }

    @PostMapping("/{id}/withdraw")
    @Operation(summary = "撤回要货单")
    @OperationLog(module = "门店要货", operationType = "撤回", description = "门店撤回要货单，ID: #{#id}")
    public Result<Void> withdraw(@PathVariable Long id) {
        storePurchaseRequestService.withdraw(id);
        return Result.success();
    }

    @PostMapping("/{id}/reject-ack")
    @Operation(summary = "确认已读驳回提醒")
    public Result<Void> ackRejected(@PathVariable Long id) {
        storePurchaseRequestService.ackRejected(id);
        return Result.success();
    }

    private Long currentStoreId() {
        StoreAccount account = (StoreAccount) StpUtil.getTokenSession().get("account");
        if (account == null) {
            throw new BusinessException("NOT_LOGGED_IN", "未登录或登录已过期");
        }
        return account.getStoreId();
    }
}
