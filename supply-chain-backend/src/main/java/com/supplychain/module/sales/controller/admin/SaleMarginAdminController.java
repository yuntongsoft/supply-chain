package com.supplychain.module.sales.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.supplychain.common.dto.Result;
import com.supplychain.module.sales.dto.SaleMarginReportDTO;
import com.supplychain.module.sales.service.SaleMarginService;
import com.supplychain.module.sales.vo.SaleMarginQueryVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理端 - 毛利报表 Controller
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/sales/report")
@Tag(name = "SaleMarginAdminController", description = "毛利报表")
@RequiredArgsConstructor
public class SaleMarginAdminController {

    private final SaleMarginService saleMarginService;

    @GetMapping("/margin")
    @Operation(summary = "毛利报表（期间销售额、退款、成本快照与毛利率）")
    @SaCheckPermission("saleReport:view")
    public Result<SaleMarginReportDTO> margin(SaleMarginQueryVO query) {
        return Result.success(saleMarginService.report(query));
    }
}
