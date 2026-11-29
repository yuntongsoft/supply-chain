package com.supplychain.module.sales.controller.store;

import cn.dev33.satoken.stp.StpUtil;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.sales.dto.SaleOrderDTO;
import com.supplychain.module.sales.service.SaleOrderService;
import com.supplychain.module.sales.support.SalesSupport;
import com.supplychain.module.sales.vo.SaleOrderQueryVO;
import com.supplychain.module.sales.vo.SaleOrderSaveVO;
import com.supplychain.module.store.entity.StoreAccount;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 门店小程序端 - 销售单 Controller
 * 门店手工补录或登记当日销售，提交即扣减本店库存
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@Slf4j
@RestController
@RequestMapping("/api/store/sales/order")
@Tag(name = "SaleOrderStoreController", description = "门店端销售登记")
@RequiredArgsConstructor
public class SaleOrderStoreController {

    private final SaleOrderService saleOrderService;

    @GetMapping("/list")
    @Operation(summary = "本店销售单列表")
    public Result<PageResult<SaleOrderDTO>> list(@Valid PageParam param, SaleOrderQueryVO query) {
        query.setStoreId(getCurrentStoreId());
        PageResult<SaleOrderDTO> page = saleOrderService.pageSales(param, query);
        SalesSupport.maskOrderCost(page.getRecords());
        return Result.success(page);
    }

    @GetMapping("/{id}")
    @Operation(summary = "销售单详情")
    public Result<SaleOrderDTO> detail(@PathVariable Long id) {
        SaleOrderDTO dto = saleOrderService.detail(id, getCurrentStoreId());
        SalesSupport.maskCost(dto);
        return Result.success(dto);
    }

    @PostMapping("/create")
    @Operation(summary = "登记销售单")
    @OperationLog(module = "门店销售", operationType = "新增", description = "门店登记销售单")
    public Result<Long> create(@RequestBody SaleOrderSaveVO saveVO) {
        return Result.success(saleOrderService.create(saveVO, getCurrentStoreId()));
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "作废本店销售单")
    @OperationLog(module = "门店销售", operationType = "作废", description = "门店作废销售单，ID: #{#id}")
    public Result<Void> cancel(@PathVariable Long id) {
        saleOrderService.cancel(id, getCurrentStoreId());
        return Result.success();
    }

    private Long getCurrentStoreId() {
        StoreAccount account = (StoreAccount) StpUtil.getTokenSession().get("account");
        if (account == null) {
            throw new BusinessException("NOT_LOGIN", "未登录或登录已过期");
        }
        return account.getStoreId();
    }
}
