package com.supplychain.module.sales.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.module.sales.dto.SaleReturnDTO;
import com.supplychain.module.sales.service.SaleReturnService;
import com.supplychain.module.sales.vo.SaleReturnQueryVO;
import com.supplychain.module.sales.vo.SaleReturnSaveVO;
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
 * 管理后台 - 销售退货 Controller
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/sales/return")
@Tag(name = "SaleReturnAdminController", description = "销售退货登记与作废")
@SaCheckPermission("saleReturn:view")
@RequiredArgsConstructor
public class SaleReturnAdminController {

    private final SaleReturnService saleReturnService;

    @GetMapping("/list")
    @Operation(summary = "销售退货列表（跨门店）")
    public Result<PageResult<SaleReturnDTO>> list(@Valid PageParam param, SaleReturnQueryVO query) {
        return Result.success(saleReturnService.pageReturns(param, query));
    }

    @GetMapping("/{id}")
    @Operation(summary = "销售退货详情")
    public Result<SaleReturnDTO> detail(@PathVariable Long id) {
        return Result.success(saleReturnService.detail(id, null));
    }

    @PostMapping("/create")
    @SaCheckPermission("saleReturn:create")
    @Operation(summary = "登记销售退货，按原销售明细冲减")
    @OperationLog(module = "销售退货", operationType = "新增", description = "登记销售退货")
    public Result<Long> create(@RequestBody SaleReturnSaveVO saveVO) {
        return Result.success(saleReturnService.create(saveVO, null));
    }

    @PostMapping("/{id}/cancel")
    @SaCheckPermission("saleReturn:cancel")
    @Operation(summary = "作废销售退货单并回滚库存")
    @OperationLog(module = "销售退货", operationType = "作废", description = "作废销售退货单，ID: #{#id}")
    public Result<Void> cancel(@PathVariable Long id) {
        saleReturnService.cancel(id, null);
        return Result.success();
    }
}
