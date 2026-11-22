package com.supplychain.module.wms.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.module.wms.vo.WmsStocktakeAuditVO;
import com.supplychain.module.wms.dto.WmsStocktakeOrderDTO;
import com.supplychain.module.wms.vo.WmsStocktakeSaveVO;
import com.supplychain.module.wms.service.WmsStocktakeService;
import com.supplychain.module.wms.vo.WmsStocktakeQueryVO;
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
 * 管理后台 - 盘点单 Controller
 * 总部在此代登记盘点单并审核门店提交的差异
 *
 * @author supply-chain
 * @since 2026-11-21
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/wms/stocktake")
@Tag(name = "WmsStocktakeAdminController", description = "盘点单登记与审核")
@SaCheckPermission("wmsStocktake:view")
@RequiredArgsConstructor
public class WmsStocktakeAdminController {

    private final WmsStocktakeService wmsStocktakeService;

    @GetMapping("/list")
    @Operation(summary = "盘点单列表（跨门店）")
    public Result<PageResult<WmsStocktakeOrderDTO>> list(@Valid PageParam param, WmsStocktakeQueryVO query) {
        return Result.success(wmsStocktakeService.pageStocktake(param, query));
    }

    @GetMapping("/{id}")
    @Operation(summary = "盘点单详情")
    public Result<WmsStocktakeOrderDTO> detail(@PathVariable Long id) {
        return Result.success(wmsStocktakeService.detail(id, null));
    }

    @PostMapping("/create")
    @SaCheckPermission("wmsStocktake:create")
    @Operation(summary = "总部代登记盘点单")
    @OperationLog(module = "盘点单", operationType = "新增", description = "总部代登记盘点单")
    public Result<Long> create(@RequestBody WmsStocktakeSaveVO saveVO) {
        return Result.success(wmsStocktakeService.create(saveVO, null));
    }

    @PostMapping("/{id}/audit")
    @SaCheckPermission("wmsStocktake:audit")
    @Operation(summary = "审核盘点单")
    @OperationLog(module = "盘点单", operationType = "审核", description = "审核盘点单，ID: #{#id}")
    public Result<Void> audit(@PathVariable Long id, @RequestBody WmsStocktakeAuditVO auditVO) {
        wmsStocktakeService.audit(id, auditVO);
        return Result.success();
    }

    @PostMapping("/{id}/cancel")
    @SaCheckPermission("wmsStocktake:cancel")
    @Operation(summary = "作废待审核盘点单")
    @OperationLog(module = "盘点单", operationType = "作废", description = "作废盘点单，ID: #{#id}")
    public Result<Void> cancel(@PathVariable Long id) {
        wmsStocktakeService.cancel(id, null);
        return Result.success();
    }
}
