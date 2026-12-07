package com.supplychain.module.report.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.Result;
import com.supplychain.module.report.dto.PurchaseStatsDTO;
import com.supplychain.module.report.dto.ReportQaDTO;
import com.supplychain.module.report.dto.StoreStatsDTO;
import com.supplychain.module.report.dto.SupplierStatsDTO;
import com.supplychain.module.report.dto.WeeklyReportDTO;
import com.supplychain.module.report.service.ReportService;
import com.supplychain.module.report.support.ReportQaSupport;
import com.supplychain.module.report.support.WeeklyReportSupport;
import com.supplychain.module.report.vo.ReportAskVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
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

    private final ReportService reportService;
    private final ReportQaSupport reportQaSupport;
    private final WeeklyReportSupport weeklyReportSupport;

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

    /**
     * 报表问答：模型只把提问翻译成「查哪张报表、取哪些指标、什么区间」，取数与作答都在服务端，
     * 不生成 SQL 也不读报表之外的数据面。用 POST 是因为一次问答要落一行 ai_task_log
     */
    @PostMapping("/ai-ask")
    @Operation(summary = "报表语义层问答（只答现有三张报表的口径）")
    @OperationLog(module = "数据报表", operationType = "报表问答", description = "按提问做一次报表取数")
    public Result<ReportQaDTO> ask(@Valid @RequestBody ReportAskVO vo) {
        return Result.success(reportQaSupport.ask(vo));
    }

    /**
     * 周报：按自然周汇总采购、销售毛利与库存，数字全部来自现有报表接口，不调用模型、不落日志
     */
    @GetMapping("/weekly")
    @Operation(summary = "运营周报（采购/销售毛利/库存，含环比）")
    public Result<WeeklyReportDTO> weekly(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate weekStart) {
        return Result.success(weeklyReportSupport.weekly(weekStart));
    }

    /**
     * 周报摘要：只把区间化后的表述送出去，取数与结论句仍在服务端算。
     * 用 POST 是因为一次摘要要落一行 ai_task_log
     */
    @PostMapping("/weekly/ai-summary")
    @Operation(summary = "生成周报文字摘要（只摘要，不写库）")
    @OperationLog(module = "数据报表", operationType = "周报摘要", description = "按所选周生成周报文字摘要")
    public Result<WeeklyReportDTO> weeklySummary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate weekStart) {
        return Result.success(weeklyReportSupport.summarize(weekStart));
    }

    @GetMapping("/export")
    @SaCheckPermission("report:export")
    @Operation(summary = "报表导出")
    public void export(
            @RequestParam String reportType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            HttpServletResponse response) {
        String fileName = switch (reportType) {
            case "store" -> "门店多维分析报表";
            case "purchase" -> "采购品类分析报表";
            case "supplier" -> "供应商绩效分析报表";
            case "weekly" -> "运营周报";
            default -> "数据报表";
        } + "_" + LocalDate.now() + ".xlsx";

        // 先在内存中生成，失败时响应尚未提交，可返回正常的错误响应
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        if ("weekly".equals(reportType)) {
            // 周报只需 startDate 定位所在周，区间由服务端按自然周算
            weeklyReportSupport.export(startDate, buffer);
        } else {
            reportService.exportReport(reportType, startDate, endDate, buffer);
        }

        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition",
                "attachment; filename=" + URLEncoder.encode(fileName, StandardCharsets.UTF_8));
        response.setContentLength(buffer.size());
        try {
            buffer.writeTo(response.getOutputStream());
            response.flushBuffer();
        } catch (IOException e) {
            log.error("写出报表失败", e);
        }
    }
}
