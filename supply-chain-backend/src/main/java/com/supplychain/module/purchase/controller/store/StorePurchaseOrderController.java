package com.supplychain.module.purchase.controller.store;

import cn.dev33.satoken.stp.StpUtil;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.module.store.dto.StorePurchaseOrderDTO;
import com.supplychain.module.store.dto.StorePurchaseOrderStatisticsDTO;
import com.supplychain.module.store.entity.StoreAccount;
import com.supplychain.module.store.service.StorePurchaseOrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;

/**
 * 门店小程序端 - 采购单 Controller，提供门店采购单查询、统计与详情接口
 *
 * @author supply-chain
 * @since 2026-07-03
 */
@Slf4j
@RestController
@RequestMapping("/api/store/purchase-order")
@Tag(name = "StorePurchaseOrderController", description = "门店端采购单管理")
@RequiredArgsConstructor
public class StorePurchaseOrderController {


    /**
     * 门店采购单服务，按当前门店维度提供列表、详情与统计
     */
    private final StorePurchaseOrderService storePurchaseOrderService;

    @GetMapping("/list")
    @Operation(summary = "门店采购单列表")
    public Result<PageResult<StorePurchaseOrderDTO>> list(@Valid PageParam param,
                                                          @RequestParam(required = false) String status,
                                                          @RequestParam(required = false) String keyword) {
        Long storeId = getCurrentStoreId();
        if (storeId == null) {
            return Result.success(PageResult.of(new ArrayList<>(), 0L, param.getPageNum(), param.getPageSize()));
        }
        return Result.success(storePurchaseOrderService.getOrderList(storeId, param, status, keyword));
    }

    @GetMapping("/{id}")
    @Operation(summary = "采购单详情")
    public Result<StorePurchaseOrderDTO> detail(@PathVariable Long id) {
        Long storeId = getCurrentStoreId();
        if (storeId == null) {
            return Result.error(400, "门店信息不存在");
        }

        return Result.success(storePurchaseOrderService.getOrderDetail(id, storeId));
    }

    @GetMapping("/statistics")
    @Operation(summary = "采购单统计")
    public Result<StorePurchaseOrderStatisticsDTO> statistics() {
        Long storeId = getCurrentStoreId();
        log.info("[采购单统计] 查询门店ID: {}", storeId);
        StorePurchaseOrderStatisticsDTO statistics = storePurchaseOrderService.getStatistics(storeId);
        return Result.success(statistics);
    }

    /**
     * 从 Sa-Token 会话中取出当前登录门店账号的所属门店 ID
     *
     * @return 门店 ID，未登录或无门店时返回 null
     */
    private Long getCurrentStoreId() {
        StoreAccount account = (StoreAccount) StpUtil.getTokenSession().get("account");
        if (account == null) {
            return null;
        }
        return account.getStoreId();
    }

}
