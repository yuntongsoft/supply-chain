package com.supplychain.module.system.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.supplychain.common.ai.AiEnd;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.Result;
import com.supplychain.module.system.dto.AiEntranceDTO;
import com.supplychain.module.system.dto.AiSettingsDTO;
import com.supplychain.module.system.service.AiSettingsService;
import com.supplychain.module.system.vo.AiSettingsSaveVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理后台 - AI 状态与管理页配置 Controller
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/ai")
@Tag(name = "AiAdminController", description = "AI 状态与入口")
@RequiredArgsConstructor
public class AiAdminController {

    private final AiSettingsService aiSettingsService;

    /**
     * 权限标在方法上而非类上：类级注解会被同前缀下的 entrances 继承，
     * 采购员只有 inquiry:award 时 entrances 返回 403，表现成「开关开着却没有按钮」
     */
    @GetMapping("/settings")
    @SaCheckPermission("system:ai:view")
    @Operation(summary = "AI 配置状态")
    public Result<AiSettingsDTO> settings() {
        return Result.success(aiSettingsService.settings());
    }

    @GetMapping("/entrances")
    @Operation(summary = "管理端 AI 入口清单")
    public Result<AiEntranceDTO> entrances() {
        return Result.success(aiSettingsService.entrances(AiEnd.ADMIN));
    }

    /**
     * 开关写的是 sys_config 两行，但不走 /system/config/update：分两次保存会留下
     * 「总闸已开、环节串保存失败」的半套状态，且那要求管理员同时持有 system:config:edit。
     */
    @PutMapping("/settings")
    @SaCheckPermission("system:ai:edit")
    @Operation(summary = "保存 AI 开关")
    @OperationLog(module = "系统", operationType = "修改", description = "变更 AI 开关: #{#vo.enabled}")
    public Result<AiSettingsDTO> saveSettings(@Valid @RequestBody AiSettingsSaveVO vo) {
        return Result.success(aiSettingsService.saveSettings(vo));
    }
}
