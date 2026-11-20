package com.supplychain.module.wms.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.module.wms.dto.WmsOutboundAuditDTO;
import com.supplychain.module.wms.dto.WmsOutboundOrderDTO;
import com.supplychain.module.wms.dto.WmsOutboundSaveDTO;
import com.supplychain.module.wms.service.WmsOutboundService;
import com.supplychain.module.wms.vo.WmsOutboundQueryVO;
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
 * 管理后台 - 出库单 Controller
 * 总部在此代登记出库单并审核门店发起的申请
 *
 * @author supply-chain
 * @since 2026-11-19
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/wms/outbound")
@Tag(name = "WmsOutboundAdminController", description = "出库单登记与审核")
@SaCheckPermission("wmsOutbound:view")
@RequiredArgsConstructor
public class WmsOutboundAdminController {

    private final WmsOutboundService wmsOutboundService;

    @GetMapping("/list")
    @Operation(summary = "出库单列表（跨门店）")
    public Result<PageResult<WmsOutboundOrderDTO>> list(@Valid PageParam param, WmsOutboundQueryVO query) {
        return Result.success(wmsOutboundService.pageOutbound(param, query));
    }

    @GetMapping("/{id}")
    @Operation(summary = "出库单详情")
    public Result<WmsOutboundOrderDTO> detail(@PathVariable Long id) {
        return Result.success(wmsOutboundService.detail(id, null));
    }

    @PostMapping("/create")
    @SaCheckPermission("wmsOutbound:create")
    @Operation(summary = "总部代登记出库单")
    @OperationLog(module = "出库单", operationType = "新增", description = "总部代登记出库单")
    public Result<Long> create(@RequestBody WmsOutboundSaveDTO saveDTO) {
        return Result.success(wmsOutboundService.create(saveDTO, null));
    }

    @PostMapping("/{id}/audit")
    @SaCheckPermission("wmsOutbound:audit")
    @Operation(summary = "审核出库单")
    @OperationLog(module = "出库单", operationType = "审核", description = "审核出库单，ID: #{#id}")
    public Result<Void> audit(@PathVariable Long id, @RequestBody WmsOutboundAuditDTO auditDTO) {
        wmsOutboundService.audit(id, auditDTO);
        return Result.success();
    }

    @PostMapping("/{id}/cancel")
    @SaCheckPermission("wmsOutbound:cancel")
    @Operation(summary = "作废待审核出库单")
    @OperationLog(module = "出库单", operationType = "作废", description = "作废出库单，ID: #{#id}")
    public Result<Void> cancel(@PathVariable Long id) {
        wmsOutboundService.cancel(id, null);
        return Result.success();
    }
}
