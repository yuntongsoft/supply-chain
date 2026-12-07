package com.supplychain.module.purchase.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.module.purchase.dto.ReplenishmentGenerateResultDTO;
import com.supplychain.module.purchase.dto.ReplenishmentPolicyDTO;
import com.supplychain.module.purchase.dto.ReplenishmentSuggestionAdminDTO;
import com.supplychain.module.purchase.service.ReplenishmentAdminService;
import com.supplychain.module.purchase.service.ReplenishmentService;
import com.supplychain.module.purchase.vo.ReplenishmentPolicySaveVO;
import com.supplychain.module.purchase.vo.ReplenishmentQueryVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

/**
 * 管理后台 - 补货建议 Controller
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/replenishment")
@SaCheckPermission("replenishment:view")
@Tag(name = "ReplenishmentController", description = "补货建议")
@RequiredArgsConstructor
public class ReplenishmentController {

    private final ReplenishmentService replenishmentService;
    private final ReplenishmentAdminService replenishmentAdminService;

    @PostMapping("/generate")
    @SaCheckPermission("replenishment:generate")
    @Operation(summary = "手动生成补货建议")
    @OperationLog(module = "补货建议", operationType = "生成", description = "按当前策略生成全部门店补货建议")
    public Result<ReplenishmentGenerateResultDTO> generate() {
        ReplenishmentGenerateResultDTO result = replenishmentService.generate();
        log.info("[补货建议] 手动生成完成: asOf={}, saved={}, pending={}, aiTask={}",
                result.getAsOfDate(), result.getSuggestionCount(), result.getPendingCount(), result.getAiTaskCount());
        return Result.success(result);
    }

    @GetMapping("/list")
    @Operation(summary = "补货建议分页")
    public Result<PageResult<ReplenishmentSuggestionAdminDTO>> list(PageParam param, ReplenishmentQueryVO query) {
        return Result.success(replenishmentAdminService.page(param, query));
    }

    @PostMapping("/{id}/ignore")
    @SaCheckPermission("replenishment:ignore")
    @Operation(summary = "忽略单行补货建议")
    @OperationLog(module = "补货建议", operationType = "忽略", description = "忽略补货建议 #{#id}")
    public Result<Void> ignore(@PathVariable Long id) {
        replenishmentAdminService.ignore(id);
        return Result.success();
    }

    @GetMapping("/policies")
    @Operation(summary = "补货策略列表")
    public Result<List<ReplenishmentPolicyDTO>> policies() {
        return Result.success(replenishmentAdminService.listPolicies());
    }

    @PostMapping("/policy")
    @SaCheckPermission("replenishment:policy")
    @Operation(summary = "新增或编辑补货策略")
    @OperationLog(module = "补货建议", operationType = "策略维护", description = "保存补货策略")
    public Result<Long> savePolicy(@Valid @RequestBody ReplenishmentPolicySaveVO vo) {
        return Result.success(replenishmentAdminService.savePolicy(vo));
    }

    @GetMapping("/export")
    @Operation(summary = "导出补货建议")
    public void export(ReplenishmentQueryVO query, HttpServletResponse response) {
        String fileName = "补货建议_" + LocalDate.now() + ".xlsx";
        // 先在内存中生成，失败时响应尚未提交，可返回正常的错误响应
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        replenishmentAdminService.export(query, buffer);

        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition",
                "attachment; filename=" + URLEncoder.encode(fileName, StandardCharsets.UTF_8));
        response.setContentLength(buffer.size());
        try {
            buffer.writeTo(response.getOutputStream());
            response.flushBuffer();
        } catch (IOException e) {
            log.error("导出补货建议失败", e);
        }
    }
}
