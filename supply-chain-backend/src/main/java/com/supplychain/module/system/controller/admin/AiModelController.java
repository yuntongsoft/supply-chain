package com.supplychain.module.system.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.module.system.dto.AiModelDTO;
import com.supplychain.module.system.service.AiModelService;
import com.supplychain.module.system.vo.AiModelSaveVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

/**
 * 管理后台 - AI 模型管理 Controller
 * 密钥只写不回显：所有出参只有 hasApiKey 与固定掩码。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/ai/model")
@SaCheckPermission("system:ai:view")
@Tag(name = "AiModelController", description = "AI 模型管理")
@RequiredArgsConstructor
public class AiModelController {

    private final AiModelService aiModelService;

    @GetMapping("/list")
    @Operation(summary = "AI 模型列表")
    public Result<PageResult<AiModelDTO>> list(@Valid PageParam param,
                                               @RequestParam(required = false) String keyword,
                                               @RequestParam(required = false) String status,
                                               @RequestParam(required = false) Integer endpointType) {
        return Result.success(aiModelService.page(param, keyword, status, endpointType));
    }

    @PostMapping("/save")
    @SaCheckPermission("system:ai:edit")
    @Operation(summary = "新增模型")
    // recordParams=false：入参里有明文密钥，落进 sys_log 就等于把密钥抄了一份到另一张表
    @OperationLog(module = "系统", operationType = "新增", description = "新增 AI 模型: #{#vo.modelName}",
            recordParams = false)
    public Result<Long> save(@Valid @RequestBody AiModelSaveVO vo) {
        return Result.success(aiModelService.save(vo));
    }

    @PutMapping("/update")
    @SaCheckPermission("system:ai:edit")
    @Operation(summary = "编辑模型")
    @OperationLog(module = "系统", operationType = "修改", description = "修改 AI 模型: #{#vo.id}",
            recordParams = false)
    public Result<Void> update(@Valid @RequestBody AiModelSaveVO vo) {
        aiModelService.update(vo);
        return Result.success();
    }

    @DeleteMapping("/{id}")
    @SaCheckPermission("system:ai:edit")
    @Operation(summary = "删除模型")
    @OperationLog(module = "系统", operationType = "删除", description = "删除 AI 模型: #{#id}")
    public Result<Void> delete(@PathVariable Long id) {
        aiModelService.delete(id);
        return Result.success();
    }

    @PutMapping("/{id}/status")
    @SaCheckPermission("system:ai:edit")
    @Operation(summary = "启用/停用模型")
    @OperationLog(module = "系统", operationType = "修改", description = "变更 AI 模型状态: #{#id}")
    public Result<Void> changeStatus(@PathVariable Long id, @RequestParam String status) {
        aiModelService.changeStatus(id, status);
        return Result.success();
    }

    @PutMapping("/{id}/default")
    @SaCheckPermission("system:ai:edit")
    @Operation(summary = "设为默认模型")
    @OperationLog(module = "系统", operationType = "修改", description = "设为默认 AI 模型: #{#id}")
    public Result<Void> setDefault(@PathVariable Long id) {
        aiModelService.setDefault(id);
        return Result.success();
    }

    /**
     * 连通测试是唯一的「关闸后仍然模型调用」例外：探针不含业务数据，
     * 关掉总闸后管理员还要能把模型配好，否则再也开不回来。
     */
    @PostMapping("/{id}/test")
    @SaCheckPermission("system:ai:test")
    @Operation(summary = "连通测试")
    @OperationLog(module = "系统", operationType = "测试", description = "AI 模型连通测试: #{#id}")
    public Result<AiModelDTO> test(@PathVariable Long id) {
        return Result.success(aiModelService.test(id));
    }
}
