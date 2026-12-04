package com.supplychain.module.system.controller.supplier;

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
 * 供应商小程序端 - AI 入口显隐 Controller，与门店端同型：只判登录态，不挂权限码
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Slf4j
@RestController
@RequestMapping("/api/supplier/ai")
@Tag(name = "SupplierAiController", description = "供应商端 AI 入口")
@RequiredArgsConstructor
public class SupplierAiController {

    private final AiSettingsService aiSettingsService;

    @GetMapping("/entrances")
    @Operation(summary = "供应商端 AI 入口清单")
    public Result<AiEntranceDTO> entrances() {
        return Result.success(aiSettingsService.entrances(AiEnd.SUPPLIER));
    }
}
