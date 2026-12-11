package com.supplychain.module.finance.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.module.finance.dto.LedgerEntryDTO;
import com.supplychain.module.finance.dto.PayableAgingDTO;
import com.supplychain.module.finance.dto.SupplierPayableDTO;
import com.supplychain.module.finance.service.PayableLedgerService;
import com.supplychain.module.finance.vo.LedgerEntryQueryVO;
import com.supplychain.module.finance.vo.PayableQueryVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理后台 - 应付台账 Controller
 * 余额与账龄都是 ledger_entry 的投影，不落第二张表
 *
 * @author supply-chain
 * @since 2026-12-10
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/finance/payable")
@Tag(name = "AdminFinancePayableController", description = "应付台账与账龄")
@SaCheckPermission("finance:payable:view")
@RequiredArgsConstructor
public class AdminFinancePayableController {

    private final PayableLedgerService payableLedgerService;

    @GetMapping("/list")
    @Operation(summary = "按供应商汇总下单承诺、应付、已开票、已付、未付与账龄")
    public Result<PageResult<SupplierPayableDTO>> list(@Valid PageParam param, PayableQueryVO query) {
        return Result.success(payableLedgerService.pagePayable(param, query));
    }

    @GetMapping("/aging")
    @Operation(summary = "同一筛选条件下的账龄分布")
    public Result<PayableAgingDTO> aging(PayableQueryVO query) {
        return Result.success(payableLedgerService.summarizeAging(query));
    }

    @GetMapping("/entry/list")
    @Operation(summary = "往来流水列表")
    public Result<PageResult<LedgerEntryDTO>> entryList(@Valid PageParam param, LedgerEntryQueryVO query) {
        return Result.success(payableLedgerService.pageEntry(param, query));
    }
}
