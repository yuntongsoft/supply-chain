package com.supplychain.module.system.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.module.system.dto.AiAdoptionMetricDTO;
import com.supplychain.module.system.dto.AiTaskLogDTO;
import com.supplychain.module.system.dto.AiTaskStatusCountDTO;
import com.supplychain.module.system.service.AiAdoptionMetricService;
import com.supplychain.module.system.service.AiTaskLogQueryService;
import com.supplychain.module.system.vo.AiAdoptionMetricQueryVO;
import com.supplychain.module.system.vo.AiTaskLogQueryVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

/**
 * 管理后台 - AI 调用记录 Controller
 * 只读视图：一行都不写 ai_task_log，也不碰业务单据，所以全部 GET
 * （POST 的要求只针对会落审计行的起草入口）。
 *
 * @author supply-chain
 * @since 2026-12-06
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/ai/log")
@SaCheckPermission("system:ai:view")
@Tag(name = "AiLogController", description = "AI 调用记录")
@RequiredArgsConstructor
public class AiLogController {

    private final AiTaskLogQueryService aiTaskLogQueryService;
    private final AiAdoptionMetricService aiAdoptionMetricService;

    @GetMapping("/list")
    @Operation(summary = "AI 调用记录列表")
    public Result<PageResult<AiTaskLogDTO>> list(@Valid PageParam param, @Valid AiTaskLogQueryVO query) {
        return Result.success(aiTaskLogQueryService.page(param, query));
    }

    @GetMapping("/status-count")
    @Operation(summary = "AI 调用记录状态计数")
    public Result<AiTaskStatusCountDTO> statusCount(@Valid AiTaskLogQueryVO query) {
        return Result.success(aiTaskLogQueryService.statusCount(query));
    }

    @GetMapping("/adoption-metrics")
    @Operation(summary = "AI 采纳效果与安全审计统计")
    public Result<AiAdoptionMetricDTO> adoptionMetrics(@Valid AiAdoptionMetricQueryVO query) {
        return Result.success(aiAdoptionMetricService.metrics(query));
    }
}
