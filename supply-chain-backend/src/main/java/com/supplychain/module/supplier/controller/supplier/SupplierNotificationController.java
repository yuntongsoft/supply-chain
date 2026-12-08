package com.supplychain.module.supplier.controller.supplier;

import cn.dev33.satoken.stp.StpUtil;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.dto.NotificationPreferenceVO;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.common.enums.ReceiverTypeEnum;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.supplier.entity.SupplierAccount;
import com.supplychain.module.system.entity.SysNotification;
import com.supplychain.module.system.service.SysNotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

import com.supplychain.module.supplier.mapper.SupplierAccountMapper;

/**
 * 供应商小程序端 - 消息通知 Controller
 *
 * @author supply-chain
 * @since 2026-07-08
 */
@Slf4j
@RestController
@RequestMapping("/api/supplier/notification")
@Tag(name = "SupplierNotificationController", description = "供应商端消息通知")
@RequiredArgsConstructor
public class SupplierNotificationController {

    /** 系统通知服务，负责通知分页查询与已读状态维护 */
    private final SysNotificationService sysNotificationService;
    /** 供应商账号 Mapper，用于读取和更新当前账号的通知偏好 */
    private final SupplierAccountMapper supplierAccountMapper;

    @GetMapping("/list")
    @Operation(summary = "供应商消息列表")
    public Result<PageResult<SysNotification>> list(@Valid PageParam param,
                                                   @RequestParam(required = false) String notifyType,
                                                   @RequestParam(required = false) Boolean unreadOnly) {
        Long receiverId = getCurrentAccountId();
        // 供应商接收者类型为 1
        return Result.success(sysNotificationService.page(param, ReceiverTypeEnum.SUPPLIER.getCode(), receiverId, notifyType, unreadOnly,null,null));
    }

    @PostMapping("/{id}/read")
    @Operation(summary = "标记已读")
    public Result<Void> markRead(@PathVariable Long id) {
        Long receiverId = getCurrentAccountId();
        sysNotificationService.markRead(id, receiverId);
        return Result.success();
    }

    @GetMapping("/unread-count")
    @Operation(summary = "未读消息数")
    public Result<Long> unreadCount() {
        Long receiverId = getCurrentAccountId();
        return Result.success(sysNotificationService.countUnread(ReceiverTypeEnum.SUPPLIER.getCode(), receiverId));
    }

    @PostMapping("/read-all")
    @Operation(summary = "全部标记已读")
    public Result<Void> readAll() {
        Long receiverId = getCurrentAccountId();
        sysNotificationService.markAllRead(receiverId, ReceiverTypeEnum.SUPPLIER.getCode());
        return Result.success();
    }

    // 通知偏好

    @GetMapping("/preference")
    @Operation(summary = "获取通知偏好")
    public Result<Map<String, Object>> getPreference() {
        SupplierAccount account = (SupplierAccount) StpUtil.getTokenSession().get("account");
        if (account == null) throw new BusinessException("未登录或登录已过期");
        SupplierAccount db = supplierAccountMapper.selectById(account.getId());
        String enabled = db != null && db.getNotificationEnabled() != null ? db.getNotificationEnabled() : StatusEnum.CommontStatus.DISABLED.getValue();
        return Result.success(Map.of("notificationEnabled", enabled));
    }

    @PostMapping("/preference")
    @Operation(summary = "更新通知偏好")
    public Result<Void> updatePreference(@Valid @RequestBody NotificationPreferenceVO body) {
        SupplierAccount account = (SupplierAccount) StpUtil.getTokenSession().get("account");
        if (account == null) throw new BusinessException("未登录或登录已过期");
        String enabled = body.getNotificationEnabled();
        SupplierAccount update = new SupplierAccount();
        update.setId(account.getId());
        update.setNotificationEnabled(enabled);
        supplierAccountMapper.updateById(update);
        // 同步更新 Session 中的账号信息
        account.setNotificationEnabled(enabled);
        StpUtil.getTokenSession().set("account", account);
        log.info("供应商通知偏好更新: accountId={}, enabled={}", account.getId(), enabled);
        return Result.success();
    }

    /**
     * 从登录 Session 中取当前供应商账号 ID，未登录时抛出异常
     *
     * @return 当前登录的供应商账号 ID
     */
    private Long getCurrentAccountId() {
        SupplierAccount account = (SupplierAccount) StpUtil.getTokenSession().get("account");
        if (account == null) {
            throw new BusinessException("未登录或登录已过期");
        }
        return account.getId();
    }
}
