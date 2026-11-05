package com.supplychain.module.system.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaMode;
import cn.hutool.core.bean.BeanUtil;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.common.validation.CreateGroup;
import com.supplychain.module.system.entity.SysNoticeConfig;
import com.supplychain.module.system.service.SysNoticeConfigService;
import com.supplychain.module.system.vo.SysNoticeConfigSaveVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.groups.Default;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 管理后台 - 消息通知配置 Controller
 *
 * @author supply-chain
 * @since 2026-06-15
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/system/notice-config")
@Tag(name = "SysNoticeConfigController", description = "消息通知配置管理")
@RequiredArgsConstructor
public class SysNoticeConfigController {

    /** 通知配置服务，维护通知模板及各推送渠道开关 */
    private final SysNoticeConfigService sysNoticeConfigService;

    @GetMapping("/list")
    // 消息管理页也要读配置，持有任一消息页面权限即可
    @SaCheckPermission(value = {"system:message:view", "system:message:config:view"}, mode = SaMode.OR)
    @Operation(summary = "配置列表")
    public Result<PageResult<SysNoticeConfig>> list(@Valid PageParam param,
                                                     @RequestParam(required = false) String noticeType,
                                                     @RequestParam(required = false) String keyword) {
        return Result.success(sysNoticeConfigService.page(param, noticeType, keyword));
    }

    @GetMapping("/all")
    @SaCheckPermission(value = {"system:message:view", "system:message:config:view"}, mode = SaMode.OR)
    @Operation(summary = "所有启用的配置")
    public Result<List<SysNoticeConfig>> listAll() {
        return Result.success(sysNoticeConfigService.listAll());
    }

    @GetMapping("/{id}")
    @SaCheckPermission("system:message:config:view")
    @Operation(summary = "获取配置详情")
    public Result<SysNoticeConfig> getById(@PathVariable Long id) {
        SysNoticeConfig config = sysNoticeConfigService.getById(id);
        if (config == null) {
            return Result.error(400, "配置不存在");
        }
        return Result.success(config);
    }

    @PostMapping("/save")
    @SaCheckPermission("system:message:edit")
    @Operation(summary = "新增配置")
    @OperationLog(module = "通知配置", operationType = "新增", description = "新增通知配置: #{#config.noticeCode}")
    public Result<Void> save(@Validated({Default.class, CreateGroup.class}) @RequestBody SysNoticeConfigSaveVO config) {
        sysNoticeConfigService.save(BeanUtil.copyProperties(config, SysNoticeConfig.class));
        log.info("新增消息通知配置: {}", config.getNoticeCode());
        return Result.success();
    }

    @PutMapping("/update")
    @SaCheckPermission("system:message:edit")
    @Operation(summary = "编辑配置")
    @OperationLog(module = "通知配置", operationType = "修改", description = "编辑通知配置，ID: #{#config.id}")
    public Result<Void> update(@Valid @RequestBody SysNoticeConfigSaveVO config) {
        if (config.getId() == null) {
            return Result.error(400, "配置ID不能为空");
        }
        sysNoticeConfigService.update(BeanUtil.copyProperties(config, SysNoticeConfig.class));
        log.info("更新消息通知配置: {}", config.getId());
        return Result.success();
    }

    @DeleteMapping("/{id}")
    @SaCheckPermission("system:message:edit")
    @Operation(summary = "删除配置")
    @OperationLog(module = "通知配置", operationType = "删除", description = "删除通知配置，ID: #{#id}")
    public Result<Void> delete(@PathVariable Long id) {
        sysNoticeConfigService.delete(id);
        log.info("删除消息通知配置: {}", id);
        return Result.success();
    }

    @PostMapping("/{id}/toggle-status")
    @SaCheckPermission("system:message:edit")
    @Operation(summary = "启用/禁用配置")
    @OperationLog(module = "通知配置", operationType = "状态切换", description = "切换通知配置状态，ID: #{#id}")
    public Result<Void> toggleStatus(@PathVariable Long id) {
        sysNoticeConfigService.toggleStatus(id);
        return Result.success();
    }

    @PostMapping("/{id}/toggle-channel")
    @SaCheckPermission("system:message:edit")
    @Operation(summary = "切换通知渠道")
    public Result<Void> toggleChannel(@PathVariable Long id,
                                       @RequestParam String channel,
                                       @RequestParam String enabled) {
        sysNoticeConfigService.toggleChannel(id, channel, enabled);
        return Result.success();
    }
}
