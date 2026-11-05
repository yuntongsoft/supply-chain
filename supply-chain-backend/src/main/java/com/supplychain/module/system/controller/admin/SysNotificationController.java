package com.supplychain.module.system.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.module.system.dto.AdminSendNoticeDTO;
import com.supplychain.module.system.dto.UnreadCountDTO;
import com.supplychain.module.system.vo.SysNotificationQueryVO;
import com.supplychain.module.system.entity.SysNotification;
import com.supplychain.module.system.service.SysNotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 管理后台 - 系统消息管理 Controller
 *
 * @author supply-chain
 * @since 2026-06-12
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/system/notification")
@Tag(name = "SysNotificationController", description = "系统消息管理")
@RequiredArgsConstructor
public class SysNotificationController {

    /** 消息服务，负责消息查询、已读标记与发送 */
    private final SysNotificationService sysNotificationService;

    @GetMapping("/list")
    @SaCheckPermission("system:message:view")
    @Operation(summary = "消息列表")
    public Result<PageResult<SysNotification>> list(@Valid PageParam param,
                                                    @ModelAttribute SysNotificationQueryVO queryVO) {
        PageResult<SysNotification> result = sysNotificationService.page(param, 
                queryVO.getReceiverType(), queryVO.getReceiverId(), queryVO.getNotifyType(), 
                null, queryVO.getKeyword(), queryVO.getIsRead());
        // 填充接收人信息
        sysNotificationService.enrichWithReceiverInfo(result.getRecords());
        return Result.success(result);
    }


    @PostMapping("/{id}/read")
    @SaCheckPermission("system:message:view")
    @Operation(summary = "标记单条消息已读")
    public Result<Void> read(@PathVariable Long id) {
        sysNotificationService.markRead(id, null);
        return Result.success();
    }

    @PostMapping("/read-all")
    @SaCheckPermission("system:message:view")
    @Operation(summary = "全部标记已读（按筛选条件）")
    @OperationLog(module = "消息管理", operationType = "全部已读", description = "全部标记已读")
    public Result<Integer> readAll(@RequestParam(required = false) String receiverType,
                                   @RequestParam(required = false) String notifyType,
                                   @RequestParam(required = false) String keyword) {
        return Result.success(sysNotificationService.markAllReadByFilter(receiverType, notifyType, keyword));
    }

    @PostMapping("/send-notice")
    @SaCheckPermission("system:message:send")
    @Operation(summary = "发送通知（管理后台简化接口）")
    @OperationLog(module = "消息管理", operationType = "发送通知", description = "发送通知: #{#dto.title}")
    public Result<Void> sendNotice(@Valid @RequestBody AdminSendNoticeDTO dto) {
        sysNotificationService.sendNotice(dto);
        return Result.success();
    }
}
