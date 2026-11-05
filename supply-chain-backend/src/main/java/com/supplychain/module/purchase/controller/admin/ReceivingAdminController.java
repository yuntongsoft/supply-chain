package com.supplychain.module.purchase.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.supplychain.common.dto.Result;
import com.supplychain.module.purchase.dto.ReceivingRecordDTO;
import com.supplychain.module.store.service.StoreReceivingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 管理后台 - 采购单收货记录 Controller
 *
 * @author supply-chain
 * @since 2026-07-01
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/purchase-order")
@SaCheckPermission("purchaseOrder:view")
@Tag(name = "ReceivingAdminController", description = "采购单收货记录")
@RequiredArgsConstructor
public class ReceivingAdminController {

    /**
     * 门店收货服务，提供按采购单查询收货记录
     */
    private final StoreReceivingService storeReceivingService;

    @GetMapping("/{id}/receivings")
    @Operation(summary = "采购单全部门店收货记录")
    public Result<List<ReceivingRecordDTO>> listByOrder(@PathVariable Long id) {
        return Result.success(storeReceivingService.listByOrder(id));
    }
}
