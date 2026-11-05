package com.supplychain.module.system.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.module.system.dto.SysLogDTO;
import com.supplychain.module.system.service.SysLogService;
import com.supplychain.module.system.vo.SysLogQueryVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 系统日志管理 Controller
 *
 * @author supply-chain
 * @since 2026-06-12
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/log")
@SaCheckPermission("system:logs:view")
@Tag(name = "LogController", description = "系统日志管理")
@RequiredArgsConstructor
public class LogController {

    /** 系统日志服务，提供操作日志的分页查询 */
    private final SysLogService sysLogService;

    @GetMapping("/list")
    @Operation(summary = "日志列表")
    public Result<PageResult<SysLogDTO>> list(@Valid PageParam param,
                                              @Valid SysLogQueryVO queryVO) {
        return Result.success(sysLogService.page(param, queryVO));
    }
}
