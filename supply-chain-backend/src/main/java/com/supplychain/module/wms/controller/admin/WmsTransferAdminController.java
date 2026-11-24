package com.supplychain.module.wms.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.module.wms.dto.WmsTransferOrderDTO;
import com.supplychain.module.wms.service.WmsTransferService;
import com.supplychain.module.wms.vo.WmsTransferAuditVO;
import com.supplychain.module.wms.vo.WmsTransferQueryVO;
import com.supplychain.module.wms.vo.WmsTransferSaveVO;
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
 * 管理后台 - 调拨单 Controller
 * 总部在此代登记调拨单并审核门店发起的调拨
 *
 * @author supply-chain
 * @since 2026-11-23
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/wms/transfer")
@Tag(name = "WmsTransferAdminController", description = "调拨单登记与审核")
@SaCheckPermission("wmsTransfer:view")
@RequiredArgsConstructor
public class WmsTransferAdminController {

    private final WmsTransferService wmsTransferService;

    @GetMapping("/list")
    @Operation(summary = "调拨单列表（跨门店）")
    public Result<PageResult<WmsTransferOrderDTO>> list(@Valid PageParam param, WmsTransferQueryVO query) {
        return Result.success(wmsTransferService.pageTransfer(param, query, null));
    }

    @GetMapping("/{id}")
    @Operation(summary = "调拨单详情")
    public Result<WmsTransferOrderDTO> detail(@PathVariable Long id) {
        return Result.success(wmsTransferService.detail(id, null));
    }

    @PostMapping("/create")
    @SaCheckPermission("wmsTransfer:create")
    @Operation(summary = "总部代登记调拨单")
    @OperationLog(module = "调拨单", operationType = "新增", description = "总部代登记调拨单")
    public Result<Long> create(@RequestBody WmsTransferSaveVO saveVO) {
        return Result.success(wmsTransferService.create(saveVO, null));
    }

    @PostMapping("/{id}/audit")
    @SaCheckPermission("wmsTransfer:audit")
    @Operation(summary = "审核调拨单")
    @OperationLog(module = "调拨单", operationType = "审核", description = "审核调拨单，ID: #{#id}")
    public Result<Void> audit(@PathVariable Long id, @RequestBody WmsTransferAuditVO auditVO) {
        wmsTransferService.audit(id, auditVO);
        return Result.success();
    }

    @PostMapping("/{id}/cancel")
    @SaCheckPermission("wmsTransfer:cancel")
    @Operation(summary = "作废待审核调拨单")
    @OperationLog(module = "调拨单", operationType = "作废", description = "作废调拨单，ID: #{#id}")
    public Result<Void> cancel(@PathVariable Long id) {
        wmsTransferService.cancel(id, null);
        return Result.success();
    }
}
