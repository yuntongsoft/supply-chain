package com.supplychain.module.wms.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.module.wms.dto.WmsInboundOrderDTO;
import com.supplychain.module.wms.service.WmsInboundService;
import com.supplychain.module.wms.vo.WmsInboundQueryVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理后台 - 入库单 Controller
 *
 * @author supply-chain
 * @since 2026-11-18
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/wms/inbound")
@Tag(name = "WmsInboundAdminController", description = "门店入库单查询与作废")
@SaCheckPermission("wmsInbound:view")
@RequiredArgsConstructor
public class WmsInboundAdminController {

    private final WmsInboundService wmsInboundService;

    @GetMapping("/list")
    @Operation(summary = "入库单列表（跨门店）")
    public Result<PageResult<WmsInboundOrderDTO>> list(@Valid PageParam param, WmsInboundQueryVO query) {
        return Result.success(wmsInboundService.pageInbound(param, query));
    }

    @GetMapping("/{id}")
    @Operation(summary = "入库单详情")
    public Result<WmsInboundOrderDTO> detail(@PathVariable Long id) {
        return Result.success(wmsInboundService.detail(id, null));
    }

    @PostMapping("/{id}/cancel")
    @SaCheckPermission("wmsInbound:cancel")
    @Operation(summary = "作废已入库的入库单并反向冲销库存")
    @OperationLog(module = "入库单", operationType = "作废", description = "作废入库单，ID: #{#id}")
    public Result<Void> cancel(@PathVariable Long id) {
        wmsInboundService.cancel(id);
        return Result.success();
    }
}
