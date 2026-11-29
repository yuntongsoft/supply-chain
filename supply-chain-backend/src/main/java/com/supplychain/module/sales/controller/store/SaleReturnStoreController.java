package com.supplychain.module.sales.controller.store;

import cn.dev33.satoken.stp.StpUtil;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.sales.dto.SaleReturnDTO;
import com.supplychain.module.sales.service.SaleReturnService;
import com.supplychain.module.sales.support.SalesSupport;
import com.supplychain.module.sales.vo.SaleReturnQueryVO;
import com.supplychain.module.sales.vo.SaleReturnSaveVO;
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
 * 门店小程序端 - 销售退货 Controller
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@Slf4j
@RestController
@RequestMapping("/api/store/sales/return")
@Tag(name = "SaleReturnStoreController", description = "门店端销售退货")
@RequiredArgsConstructor
public class SaleReturnStoreController {

    private final SaleReturnService saleReturnService;

    @GetMapping("/list")
    @Operation(summary = "本店销售退货列表")
    public Result<PageResult<SaleReturnDTO>> list(@Valid PageParam param, SaleReturnQueryVO query) {
        query.setStoreId(getCurrentStoreId());
        PageResult<SaleReturnDTO> page = saleReturnService.pageReturns(param, query);
        SalesSupport.maskReturnCost(page.getRecords());
        return Result.success(page);
    }

    @GetMapping("/{id}")
    @Operation(summary = "销售退货详情")
    public Result<SaleReturnDTO> detail(@PathVariable Long id) {
        SaleReturnDTO dto = saleReturnService.detail(id, getCurrentStoreId());
        SalesSupport.maskCost(dto);
        return Result.success(dto);
    }

    @PostMapping("/create")
    @Operation(summary = "登记销售退货")
    @OperationLog(module = "门店销售", operationType = "新增", description = "门店登记销售退货")
    public Result<Long> create(@RequestBody SaleReturnSaveVO saveVO) {
        return Result.success(saleReturnService.create(saveVO, getCurrentStoreId()));
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "作废本店销售退货单")
    @OperationLog(module = "门店销售", operationType = "作废", description = "门店作废销售退货单，ID: #{#id}")
    public Result<Void> cancel(@PathVariable Long id) {
        saleReturnService.cancel(id, getCurrentStoreId());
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
