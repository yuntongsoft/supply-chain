package com.supplychain.module.system.controller.admin;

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
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/log")
@Tag(name = "LogController", description = "系统日志管理")
@RequiredArgsConstructor
public class LogController {

    private final SysLogService sysLogService;

    @GetMapping("/list")
    @Operation(summary = "日志列表")
    public Result<PageResult<SysLogDTO>> list(@Valid PageParam param,
                                              @Valid SysLogQueryVO queryVO) {
        return Result.success(sysLogService.page(param, queryVO));
    }
}
