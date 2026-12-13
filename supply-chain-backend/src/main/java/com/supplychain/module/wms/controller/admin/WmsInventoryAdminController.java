package com.supplychain.module.wms.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.module.wms.dto.WmsCostReportDTO;
import com.supplychain.module.wms.dto.WmsInventoryDTO;
import com.supplychain.module.wms.service.WmsInventoryService;
import com.supplychain.module.wms.vo.WmsCostReportQueryVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理后台 - 门店库存 Controller
 *
 * @author supply-chain
 * @since 2026-11-18
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/wms/inventory")
@Tag(name = "门店库存查询")
@RequiredArgsConstructor
public class WmsInventoryAdminController {

    private final WmsInventoryService wmsInventoryService;

    @GetMapping("/list")
    @Operation(summary = "门店库存列表（跨门店）")
    @SaCheckPermission("wmsInventory:view")
    public Result<PageResult<WmsInventoryDTO>> list(@Valid PageParam param,
                                                    @RequestParam(required = false) Long storeId,
                                                    @RequestParam(required = false) String keyword,
                                                    @RequestParam(required = false) String batchNo) {
        return Result.success(wmsInventoryService.pageInventory(param, storeId, keyword, batchNo));
    }

    @GetMapping("/cost-report")
    @Operation(summary = "库存成本报表（当前库存成本与期间出入库、报损、盘盈亏成本）")
    @SaCheckPermission("wmsCost:view")
    public Result<WmsCostReportDTO> costReport(WmsCostReportQueryVO query) {
        return Result.success(wmsInventoryService.costReport(query));
    }
}
