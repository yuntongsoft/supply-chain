package com.supplychain.module.wms.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.module.wms.dto.WmsExpirySummaryDTO;
import com.supplychain.module.wms.dto.WmsExpiryWarningDTO;
import com.supplychain.module.wms.service.WmsExpiryWarningService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理后台 - 临期预警 Controller
 *
 * @author LiuShengDong
 * @since 2026-12-13
 */
@RestController
@RequestMapping("/api/admin/wms/expiry-warning")
@Tag(name = "临期预警查询")
@RequiredArgsConstructor
public class WmsExpiryWarningAdminController {

    private final WmsExpiryWarningService wmsExpiryWarningService;

    @GetMapping("/list")
    @Operation(summary = "临期预警列表（已过期与预警期内批次）")
    @SaCheckPermission("wmsExpiry:view")
    public Result<PageResult<WmsExpiryWarningDTO>> list(@Valid PageParam param,
                                                       @RequestParam(required = false) Integer warnDays) {
        return Result.success(wmsExpiryWarningService.pageWarning(param, warnDays));
    }

    @GetMapping("/summary")
    @Operation(summary = "临期预警汇总（已过期 / 7 天内 / 预警期内批次数）")
    @SaCheckPermission("wmsExpiry:view")
    public Result<WmsExpirySummaryDTO> summary(@RequestParam(required = false) Integer warnDays) {
        return Result.success(wmsExpiryWarningService.summary(warnDays));
    }
}
