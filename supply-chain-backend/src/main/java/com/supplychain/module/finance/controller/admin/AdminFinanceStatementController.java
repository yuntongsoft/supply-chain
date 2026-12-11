package com.supplychain.module.finance.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.supplychain.common.dto.Result;
import com.supplychain.module.finance.dto.PayableStatementDTO;
import com.supplychain.module.finance.service.PayableStatementService;
import com.supplychain.module.finance.vo.PayableStatementQueryVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

/**
 * 管理后台 - 供应商对账单 Controller
 * 表头与明细共用同一次聚合，导出只是同一份数据的另一种呈现
 *
 * @author supply-chain
 * @since 2026-12-10
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/finance/statement")
@Tag(name = "AdminFinanceStatementController", description = "供应商对账单")
@SaCheckPermission("finance:statement:view")
@RequiredArgsConstructor
public class AdminFinanceStatementController {

    private final PayableStatementService payableStatementService;

    @GetMapping("/detail")
    @Operation(summary = "对账单：期初、本期流量、期末余额与按采购单的明细行")
    public Result<PayableStatementDTO> detail(PayableStatementQueryVO query) {
        return Result.success(payableStatementService.statement(query));
    }

    @GetMapping("/export")
    @SaCheckPermission("finance:statement:export")
    @Operation(summary = "导出对账单")
    public void export(PayableStatementQueryVO query, HttpServletResponse response) {
        String fileName = "供应商对账单_" + LocalDate.now() + ".xlsx";
        // 先在内存中生成，失败时响应尚未提交，可返回正常的错误响应
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        payableStatementService.export(query, buffer);

        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition",
                "attachment; filename=" + URLEncoder.encode(fileName, StandardCharsets.UTF_8));
        response.setContentLength(buffer.size());
        try {
            buffer.writeTo(response.getOutputStream());
            response.flushBuffer();
        } catch (IOException e) {
            log.error("写出对账单失败", e);
        }
    }
}
