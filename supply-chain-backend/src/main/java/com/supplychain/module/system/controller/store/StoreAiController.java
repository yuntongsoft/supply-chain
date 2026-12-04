package com.supplychain.module.system.controller.store;

import com.supplychain.common.ai.AiEnd;
import com.supplychain.common.dto.Result;
import com.supplychain.module.system.dto.AiEntranceDTO;
import com.supplychain.module.system.service.AiSettingsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 门店小程序端 - AI 入口显隐 Controller
 * 只要登录态，不挂任何权限码：门店账号没有管理端配置权限，
 * 挂权限会让「AI 开着却看不到按钮」变成一条 403 日志。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Slf4j
@RestController
@RequestMapping("/api/store/ai")
@Tag(name = "StoreAiController", description = "门店端 AI 入口")
@RequiredArgsConstructor
public class StoreAiController {

    private final AiSettingsService aiSettingsService;

    @GetMapping("/entrances")
    @Operation(summary = "门店端 AI 入口清单")
    public Result<AiEntranceDTO> entrances() {
        return Result.success(aiSettingsService.entrances(AiEnd.STORE));
    }
}
