package com.supplychain.module.report.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.supplychain.common.dto.Result;
import com.supplychain.module.report.dto.PurchaseStatsDTO;
import com.supplychain.module.report.dto.StoreStatsDTO;
import com.supplychain.module.report.dto.SupplierStatsDTO;
import com.supplychain.module.report.service.ReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

/**
 * 管理后台 - 数据统计报表 Controller
 *
 * @author supply-chain
 * @since 2026-07-27
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/report")
@SaCheckPermission("report:view")
@Tag(name = "ReportController", description = "数据统计报表")
@RequiredArgsConstructor
public class ReportController {

    /** 报表统计业务服务 */
    private final ReportService reportService;

    @GetMapping("/store-stats")
    @Operation(summary = "门店数据报表")
    public Result<StoreStatsDTO> storeStats(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return Result.success(reportService.getStoreStats(startDate, endDate));
    }

    @GetMapping("/purchase-stats")
    @Operation(summary = "采购数据报表")
    public Result<PurchaseStatsDTO> purchaseStats(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return Result.success(reportService.getPurchaseStats(startDate, endDate));
    }

    @GetMapping("/supplier-stats")
    @Operation(summary = "供应商数据报表")
    public Result<SupplierStatsDTO> supplierStats(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return Result.success(reportService.getSupplierStats(startDate, endDate));
    }

    @GetMapping("/export")
    @SaCheckPermission("report:export")
    @Operation(summary = "报表导出")
    public void export(
            @RequestParam String reportType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            HttpServletResponse response) {
        try {
            String fileName = switch (reportType) {
                case "store" -> "门店多维分析报表";
                case "purchase" -> "采购品类分析报表";
                case "supplier" -> "供应商绩效分析报表";
                default -> "数据报表";
            } + "_" + LocalDate.now() + ".xlsx";

            response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            response.setHeader("Content-Disposition",
                    "attachment; filename=" + URLEncoder.encode(fileName, StandardCharsets.UTF_8));

            reportService.exportReport(reportType, startDate, endDate, response.getOutputStream());
            response.flushBuffer();
        } catch (Exception e) {
            log.error("导出报表失败", e);
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
    }
}
