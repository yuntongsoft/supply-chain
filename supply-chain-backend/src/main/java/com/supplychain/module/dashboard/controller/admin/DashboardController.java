package com.supplychain.module.dashboard.controller.admin;

import com.supplychain.common.dto.Result;
import com.supplychain.module.dashboard.dto.DashboardDTO;
import com.supplychain.module.dashboard.service.DashboardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * 首页看板 Controller
 * 管理端总览页，当前定位不按岗位区分可见性，登录了管理端就能看，因此不挂按钮权限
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

    private final DashboardService dashboardService;

    @GetMapping("/statistics")
    @Operation(summary = "获取首页统计数据")
    public Result<DashboardDTO> statistics(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return Result.success(dashboardService.getStatistics(startDate, endDate));
    }
}
