package com.supplychain.module.dashboard.controller.admin;

import com.supplychain.common.dto.Result;
import com.supplychain.module.dashboard.dto.DashboardDTO;
import com.supplychain.module.dashboard.service.DashboardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 首页看板 Controller
 *
 * @author supply-chain
 * @since 2026-07-20
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/dashboard")
@Tag(name = "DashboardController", description = "首页看板")
@RequiredArgsConstructor
public class DashboardController {

    /** 首页看板业务服务 */
    private final DashboardService dashboardService;

    @GetMapping("/statistics")
    @Operation(summary = "获取首页统计数据")
    public Result<DashboardDTO> statistics() {
        return Result.success(dashboardService.getStatistics());
    }
}
