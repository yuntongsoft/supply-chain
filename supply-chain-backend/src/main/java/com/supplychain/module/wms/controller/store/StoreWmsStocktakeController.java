package com.supplychain.module.wms.controller.store;

import cn.dev33.satoken.stp.StpUtil;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.store.entity.StoreAccount;
import com.supplychain.module.wms.dto.WmsStocktakeOrderDTO;
import com.supplychain.module.wms.service.WmsStocktakeService;
import com.supplychain.module.wms.support.WmsStoreViewSupport;
import com.supplychain.module.wms.vo.WmsStocktakeCountVO;
import com.supplychain.module.wms.vo.WmsStocktakeQueryVO;
import com.supplychain.module.wms.vo.WmsStocktakeSaveVO;
import com.supplychain.module.wms.vo.WmsStocktakeSubmitVO;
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

/**
 * 门店小程序端 - 盘点 Controller
 * 门店只能录入本店的清点结果与撤回，差异改账由总部审核触发
 *
 * @author supply-chain
 * @since 2026-11-21
 */
@Slf4j
@RestController
@RequestMapping("/api/store/wms/stocktake")
@Tag(name = "StoreWmsStocktakeController", description = "门店端盘点")
@RequiredArgsConstructor
public class StoreWmsStocktakeController {

    private final WmsStocktakeService wmsStocktakeService;

    @GetMapping("/list")
    @Operation(summary = "本店盘点单列表")
    public Result<PageResult<WmsStocktakeOrderDTO>> list(@Valid PageParam param, WmsStocktakeQueryVO query) {
        query.setStoreId(getCurrentStoreId());
        PageResult<WmsStocktakeOrderDTO> page = wmsStocktakeService.pageStocktake(param, query);
        WmsStoreViewSupport.maskStocktakeList(page.getRecords());
        return Result.success(page);
    }

    @GetMapping("/{id}")
    @Operation(summary = "盘点单详情")
    public Result<WmsStocktakeOrderDTO> detail(@PathVariable Long id) {
        WmsStocktakeOrderDTO dto = wmsStocktakeService.detail(id, getCurrentStoreId());
        WmsStoreViewSupport.maskStocktake(dto);
        return Result.success(dto);
    }

    @PostMapping("/create")
    @Operation(summary = "发起盘点")
    @OperationLog(module = "门店盘点", operationType = "新增", description = "门店发起盘点")
    public Result<Long> create(@RequestBody WmsStocktakeSaveVO saveVO) {
        return Result.success(wmsStocktakeService.create(saveVO, getCurrentStoreId()));
    }

    @PostMapping("/{id}/withdraw")
    @Operation(summary = "撤回待审核的盘点单")
    @OperationLog(module = "门店盘点", operationType = "作废", description = "门店撤回盘点单，ID: #{#id}")
    public Result<Void> withdraw(@PathVariable Long id) {
        wmsStocktakeService.cancel(id, getCurrentStoreId());
        return Result.success();
    }

    @PostMapping("/{id}/save")
    @Operation(summary = "保存全盘实盘数量（可分批）")
    @OperationLog(module = "门店盘点", operationType = "修改", description = "门店保存全盘清点，ID: #{#id}")
    public Result<Void> saveCount(@PathVariable Long id, @RequestBody WmsStocktakeCountVO countVO) {
        wmsStocktakeService.saveCount(id, countVO, getCurrentStoreId());
        return Result.success();
    }

    @PostMapping("/{id}/submit")
    @Operation(summary = "提交全盘结果等待总部审核")
    @OperationLog(module = "门店盘点", operationType = "提交", description = "门店提交全盘结果，ID: #{#id}")
    public Result<Void> submit(@PathVariable Long id,
                               @RequestBody(required = false) WmsStocktakeSubmitVO submitVO) {
        wmsStocktakeService.submit(id, submitVO, getCurrentStoreId());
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
