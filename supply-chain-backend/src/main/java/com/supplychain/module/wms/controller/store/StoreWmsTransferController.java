package com.supplychain.module.wms.controller.store;

import cn.dev33.satoken.stp.StpUtil;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.store.entity.StoreAccount;
import com.supplychain.module.wms.dto.WmsTransferOrderDTO;
import com.supplychain.module.wms.dto.WmsTransferStoreOptionDTO;
import com.supplychain.module.wms.service.WmsTransferService;
import com.supplychain.module.wms.support.WmsStoreViewSupport;
import com.supplychain.module.wms.vo.WmsTransferQueryVO;
import com.supplychain.module.wms.vo.WmsTransferReceiveVO;
import com.supplychain.module.wms.vo.WmsTransferSaveVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 门店小程序端 - 调拨 Controller
 * 门店只能以本店为调出方发起与撤回，调入方确认收货；审核由总部完成
 *
 * @author supply-chain
 * @since 2026-11-23
 */
@Slf4j
@RestController
@RequestMapping("/api/store/wms/transfer")
@Tag(name = "StoreWmsTransferController", description = "门店端调拨")
@RequiredArgsConstructor
public class StoreWmsTransferController {

    private final WmsTransferService wmsTransferService;

    @GetMapping("/list")
    @Operation(summary = "本店调拨单列表（调出与调入）")
    public Result<PageResult<WmsTransferOrderDTO>> list(@Valid PageParam param, WmsTransferQueryVO query) {
        PageResult<WmsTransferOrderDTO> page = wmsTransferService.pageTransfer(param, query, getCurrentStoreId());
        WmsStoreViewSupport.maskTransferList(page.getRecords());
        return Result.success(page);
    }

    @GetMapping("/{id}")
    @Operation(summary = "调拨单详情")
    public Result<WmsTransferOrderDTO> detail(@PathVariable Long id) {
        WmsTransferOrderDTO dto = wmsTransferService.detail(id, getCurrentStoreId());
        WmsStoreViewSupport.maskTransfer(dto);
        return Result.success(dto);
    }

    @GetMapping("/stores")
    @Operation(summary = "可调入门店列表（不含本店）")
    public Result<List<WmsTransferStoreOptionDTO>> stores() {
        return Result.success(wmsTransferService.transferTargetStores(getCurrentStoreId()));
    }

    @PostMapping("/create")
    @Operation(summary = "发起调拨")
    @OperationLog(module = "门店调拨", operationType = "新增", description = "门店发起调拨")
    public Result<Long> create(@RequestBody WmsTransferSaveVO saveVO) {
        return Result.success(wmsTransferService.create(saveVO, getCurrentStoreId()));
    }

    @PostMapping("/{id}/withdraw")
    @Operation(summary = "撤回待审核的调拨单")
    @OperationLog(module = "门店调拨", operationType = "作废", description = "门店撤回调拨单，ID: #{#id}")
    public Result<Void> withdraw(@PathVariable Long id) {
        wmsTransferService.cancel(id, getCurrentStoreId());
        return Result.success();
    }

    @PostMapping("/{id}/receive")
    @Operation(summary = "确认收货（仅调入门店）")
    @OperationLog(module = "门店调拨", operationType = "收货", description = "门店确认调拨收货，ID: #{#id}")
    public Result<Void> receive(@PathVariable Long id, @RequestBody(required = false) WmsTransferReceiveVO receiveVO) {
        wmsTransferService.receive(id, receiveVO, getCurrentStoreId());
        return Result.success();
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
