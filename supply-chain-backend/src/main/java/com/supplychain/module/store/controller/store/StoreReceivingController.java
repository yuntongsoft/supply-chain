package com.supplychain.module.store.controller.store;

import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.module.purchase.dto.ReceivingRecordDTO;
import com.supplychain.module.store.dto.StorePendingReceivingDTO;
import com.supplychain.module.store.service.StoreReceivingService;
import com.supplychain.module.store.vo.StoreReceivingAbnormalVO;
import com.supplychain.module.store.vo.StoreReceivingConfirmVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

/**
 * 门店小程序端 - 收货确认管理 Controller
 *
 * @author supply-chain
 * @since 2026-06-29
 */
@Slf4j
@RestController
@RequestMapping("/api/store/receiving")
@Tag(name = "StoreReceivingController", description = "门店端收货确认管理")
@RequiredArgsConstructor
public class StoreReceivingController {

    /** 门店收货服务，负责待收货、收货历史、确认收货与异常上报 */
    private final StoreReceivingService storeReceivingService;

    @GetMapping("/pending-list")
    @Operation(summary = "待收货列表（支持状态筛选）")
    public Result<PageResult<StorePendingReceivingDTO>> pendingList(@Valid PageParam param,
                                                                     @RequestParam(required = false) String status) {
        return Result.success(storeReceivingService.getPendingList(param, status));
    }

    @GetMapping("/history-list")
    @Operation(summary = "历史收货记录")
    public Result<PageResult<ReceivingRecordDTO>> historyList(@Valid PageParam param,
                                                           @RequestParam(required = false) String startTime,
                                                           @RequestParam(required = false) String endTime) {
        return Result.success(storeReceivingService.getHistoryList(param, startTime, endTime));
    }

    @PostMapping("/{id}/confirm")
    @Operation(summary = "确认收货")
    @OperationLog(module = "门店收货", operationType = "确认收货", description = "确认收货，订单ID: #{#id}")
    public Result<Void> confirm(@PathVariable Long id, @Valid @RequestBody StoreReceivingConfirmVO vo) {
        storeReceivingService.confirm(id, vo);
        log.info("门店确认收货, orderId: {}", id);
        return Result.success();
    }

    @PostMapping("/{id}/report-abnormal")
    @Operation(summary = "提交异常工单")
    @OperationLog(module = "门店收货", operationType = "异常提交", description = "提交异常工单，订单ID: #{#id}")
    public Result<Void> reportAbnormal(@PathVariable Long id, @Valid @RequestBody StoreReceivingAbnormalVO vo) {
        storeReceivingService.reportAbnormal(id, vo);
        log.info("门店提交异常工单, orderId: {}", id);
        return Result.success();
    }
}
