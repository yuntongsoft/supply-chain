package com.supplychain.module.wms.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.module.wms.dto.WmsInventoryLogDTO;
import com.supplychain.module.wms.service.WmsInventoryService;
import com.supplychain.module.wms.vo.WmsInventoryLogQueryVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理后台 - 库存流水 Controller
 *
 * @author supply-chain
 * @since 2026-11-18
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/wms/inventory/log")
@Tag(name = "WmsInventoryLogAdminController", description = "库存流水查询")
@RequiredArgsConstructor
public class WmsInventoryLogAdminController {

    private final WmsInventoryService wmsInventoryService;

    @GetMapping("/list")
    @Operation(summary = "库存流水列表")
    @SaCheckPermission("wmsLog:view")
    public Result<PageResult<WmsInventoryLogDTO>> list(@Valid PageParam param, WmsInventoryLogQueryVO query) {
        return Result.success(wmsInventoryService.pageLogs(param, query));
    }
}
