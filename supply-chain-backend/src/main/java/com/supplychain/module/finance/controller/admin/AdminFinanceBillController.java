package com.supplychain.module.finance.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.module.finance.dto.FinanceBillDTO;
import com.supplychain.module.finance.service.FinanceBillService;
import com.supplychain.module.finance.vo.FinanceBillAuditVO;
import com.supplychain.module.finance.vo.FinanceBillQueryVO;
import com.supplychain.module.finance.vo.FinanceBillSaveVO;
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
 * 管理后台 - 结算单 Controller
 * 发票登记与付款登记在此收口，确认后才写往来台账
 *
 * @author supply-chain
 * @since 2026-12-10
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/finance/bill")
@Tag(name = "AdminFinanceBillController", description = "结算单登记与审核")
@SaCheckPermission("finance:bill:view")
@RequiredArgsConstructor
public class AdminFinanceBillController {

    private final FinanceBillService financeBillService;

    @GetMapping("/list")
    @Operation(summary = "结算单列表")
    public Result<PageResult<FinanceBillDTO>> list(@Valid PageParam param, FinanceBillQueryVO query) {
        return Result.success(financeBillService.pageBill(param, query));
    }

    @GetMapping("/{id}")
    @Operation(summary = "结算单详情")
    public Result<FinanceBillDTO> detail(@PathVariable Long id) {
        return Result.success(financeBillService.detail(id));
    }

    @PostMapping("/create")
    @SaCheckPermission("finance:bill:create")
    @Operation(summary = "登记发票或付款单")
    @OperationLog(module = "结算单", operationType = "新增", description = "登记结算单")
    public Result<Long> create(@Valid @RequestBody FinanceBillSaveVO saveVO) {
        return Result.success(financeBillService.create(saveVO));
    }

    @PostMapping("/{id}/audit")
    @SaCheckPermission("finance:bill:audit")
    @Operation(summary = "审核结算单，确认时按明细写往来台账分录")
    @OperationLog(module = "结算单", operationType = "审核", description = "审核结算单，ID: #{#id}")
    public Result<Void> audit(@PathVariable Long id, @Valid @RequestBody FinanceBillAuditVO auditVO) {
        financeBillService.audit(id, auditVO);
        return Result.success();
    }

    @PostMapping("/{id}/cancel")
    @SaCheckPermission("finance:bill:cancel")
    @Operation(summary = "作废结算单，已确认单据按明细写反向行")
    @OperationLog(module = "结算单", operationType = "作废", description = "作废结算单，ID: #{#id}")
    public Result<Void> cancel(@PathVariable Long id) {
        financeBillService.cancel(id);
        return Result.success();
    }
}
