package com.supplychain.module.wms.controller.store;

import cn.dev33.satoken.stp.StpUtil;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.store.entity.StoreAccount;
import com.supplychain.module.wms.dto.WmsInventoryDTO;
import com.supplychain.module.wms.dto.WmsInventoryLogDTO;
import com.supplychain.module.wms.dto.WmsInventorySummaryDTO;
import com.supplychain.module.wms.service.WmsInventoryService;
import com.supplychain.module.wms.vo.WmsInventoryLogQueryVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 门店小程序端 - 门店库存 Controller
 *
 * @author supply-chain
 * @since 2026-11-18
 */
@Slf4j
@RestController
@RequestMapping("/api/store/wms/inventory")
@Tag(name = "StoreWmsInventoryController", description = "门店端库存查询")
@RequiredArgsConstructor
public class StoreWmsInventoryController {

    private final WmsInventoryService wmsInventoryService;

    @GetMapping("/list")
    @Operation(summary = "门店库存列表")
    public Result<PageResult<WmsInventoryDTO>> list(@Valid PageParam param,
                                                    @RequestParam(required = false) String keyword) {
        PageResult<WmsInventoryDTO> page = wmsInventoryService.pageInventory(param, getCurrentStoreId(), keyword);
        page.getRecords().forEach(row -> {
            row.setUnitCost(null);
            row.setAmount(null);
        });
        return Result.success(page);
    }

    @GetMapping("/summary")
    @Operation(summary = "门店库存汇总")
    public Result<WmsInventorySummaryDTO> summary() {
        return Result.success(wmsInventoryService.summary(getCurrentStoreId()));
    }

    @GetMapping("/log/list")
    @Operation(summary = "门店库存流水")
    public Result<PageResult<WmsInventoryLogDTO>> logList(@Valid PageParam param, WmsInventoryLogQueryVO query) {
        // 门店端一律以登录态门店为准，忽略入参里的 storeId
        query.setStoreId(getCurrentStoreId());
        PageResult<WmsInventoryLogDTO> page = wmsInventoryService.pageLogs(param, query);
        page.getRecords().forEach(row -> {
            row.setUnitCost(null);
            row.setCostAmount(null);
        });
        return Result.success(page);
    }

    /**
     * 从登录 Session 取当前门店账号所属的门店 ID，未登录时抛出异常
     */
    private Long getCurrentStoreId() {
        StoreAccount account = (StoreAccount) StpUtil.getTokenSession().get("account");
        if (account == null) {
            throw new BusinessException("NOT_LOGIN", "未登录或登录已过期");
        }
        return account.getStoreId();
    }
}
