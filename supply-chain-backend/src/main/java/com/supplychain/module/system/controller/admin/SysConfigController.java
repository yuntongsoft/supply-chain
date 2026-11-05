package com.supplychain.module.system.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.module.system.dto.SysConfigDTO;
import com.supplychain.module.system.entity.SysConfig;
import com.supplychain.module.system.service.SysConfigService;
import com.supplychain.module.system.vo.SysConfigAddVO;
import com.supplychain.module.system.vo.SysConfigUpdateVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

/**
 * 管理后台 - 系统参数配置 Controller
 *
 * @author supply-chain
 * @since 2026-06-12
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/system/config")
@SaCheckPermission("system:config:view")
@Tag(name = "SysConfigController", description = "系统参数配置")
@RequiredArgsConstructor
public class SysConfigController {

    /** 系统参数服务，负责参数的增删改查 */
    private final SysConfigService sysConfigService;

    @GetMapping("/list")
    @Operation(summary = "系统参数列表")
    public Result<PageResult<SysConfigDTO>> list(@Valid PageParam param,
                                              @RequestParam(required = false) String configGroup,
                                              @RequestParam(required = false) String keyword, @RequestParam(required = false) String status) {
        return Result.success(sysConfigService.page(param, configGroup, keyword,status));
    }

    @PostMapping("/save")
    @SaCheckPermission("system:config:edit")
    @Operation(summary = "新增参数")
    @OperationLog(module = "系统", operationType = "新增", description = "新增系统参数: #{#config.configKey}")
    public Result<Void> save(@Valid @RequestBody SysConfigAddVO config) {
        if (config.getConfigKey() == null || config.getConfigKey().isEmpty()) {
            return Result.error(400, "参数键不能为空");
        }
        if (config.getConfigValue() == null) {
            return Result.error(400, "参数值不能为空");
        }
        sysConfigService.save(config);
        log.info("新增系统参数: {}", config.getConfigKey());
        return Result.success();
    }

    @PutMapping("/update")
    @SaCheckPermission("system:config:edit")
    @Operation(summary = "编辑参数")
    @OperationLog(module = "系统", operationType = "修改", description = "修改系统参数: #{#config.configKey}")
    public Result<Void> update(@Valid @RequestBody SysConfigUpdateVO config) {
        if (config.getId() == null) {
            return Result.error(400, "参数ID不能为空");
        }
        sysConfigService.update(config);
        log.info("更新系统参数: {}", config.getId());
        return Result.success();
    }

    @DeleteMapping("/{id}")
    @SaCheckPermission("system:config:edit")
    @Operation(summary = "删除参数")
    @OperationLog(module = "系统", operationType = "删除", description = "删除系统参数")
    public Result<Void> delete(@PathVariable Long id) {
        sysConfigService.delete(id);
        log.info("删除系统参数: {}", id);
        return Result.success();
    }

    @GetMapping("/by-code/{code}")
    @Operation(summary = "按标识查询参数值")
    public Result<SysConfigDTO> getByCode(@PathVariable String code) {
        return Result.success(sysConfigService.getByCode(code));
    }

    @GetMapping("/{id}")
    @Operation(summary = "获取参数详情")
    public Result<SysConfigDTO> getById(@PathVariable Long id) {
        return Result.success(sysConfigService.getById(id));
    }
}
