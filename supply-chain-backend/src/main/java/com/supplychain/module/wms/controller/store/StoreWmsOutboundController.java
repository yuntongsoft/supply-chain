package com.supplychain.module.wms.controller.store;

import cn.dev33.satoken.stp.StpUtil;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.file.dto.UploadFileDto;
import com.supplychain.module.file.service.FileUploadInfoService;
import com.supplychain.module.store.entity.StoreAccount;
import com.supplychain.module.wms.dto.WmsOutboundOrderDTO;
import com.supplychain.module.wms.vo.WmsOutboundSaveVO;
import com.supplychain.module.wms.service.WmsOutboundService;
import com.supplychain.module.wms.support.WmsStoreViewSupport;
import com.supplychain.module.wms.vo.WmsOutboundQueryVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

/**
 * 门店小程序端 - 出库申请 Controller
 * 门店只能发起与撤回自己的出库申请，扣减库存由总部审核触发
 *
 * @author supply-chain
 * @since 2026-11-19
 */
@Slf4j
@RestController
@RequestMapping("/api/store/wms/outbound")
@Tag(name = "StoreWmsOutboundController", description = "门店端出库申请")
@RequiredArgsConstructor
public class StoreWmsOutboundController {

    private final WmsOutboundService wmsOutboundService;

    /**
     * 文件上传服务，报损凭证图片由门店现场拍摄后上传
     */
    private final FileUploadInfoService fileUploadService;

    @GetMapping("/list")
    @Operation(summary = "本店出库单列表")
    public Result<PageResult<WmsOutboundOrderDTO>> list(@Valid PageParam param, WmsOutboundQueryVO query) {
        query.setStoreId(getCurrentStoreId());
        PageResult<WmsOutboundOrderDTO> page = wmsOutboundService.pageOutbound(param, query);
        WmsStoreViewSupport.maskOutboundList(page.getRecords());
        return Result.success(page);
    }

    @GetMapping("/{id}")
    @Operation(summary = "出库单详情")
    public Result<WmsOutboundOrderDTO> detail(@PathVariable Long id) {
        WmsOutboundOrderDTO dto = wmsOutboundService.detail(id, getCurrentStoreId());
        WmsStoreViewSupport.maskOutbound(dto);
        return Result.success(dto);
    }

    @PostMapping("/create")
    @Operation(summary = "发起出库申请")
    @OperationLog(module = "门店出库", operationType = "新增", description = "门店发起出库申请")
    public Result<Long> create(@RequestBody WmsOutboundSaveVO saveVO) {
        return Result.success(wmsOutboundService.create(saveVO, getCurrentStoreId()));
    }

    @PostMapping("/{id}/withdraw")
    @Operation(summary = "撤回待审核的出库申请")
    @OperationLog(module = "门店出库", operationType = "作废", description = "门店撤回出库申请，ID: #{#id}")
    public Result<Void> withdraw(@PathVariable Long id) {
        wmsOutboundService.cancel(id, getCurrentStoreId());
        return Result.success();
    }

    @PostMapping("/material/upload")
    @Operation(summary = "上传出库凭证图片")
    public Result<UploadFileDto> uploadMaterial(@RequestPart("file") MultipartFile file) throws IOException {
        return Result.success(fileUploadService.upload(file));
    }

    @GetMapping("/material/getFilePreviewUrl")
    @Operation(summary = "获取出库凭证预览地址")
    public Result<String> getFilePreviewUrl(@RequestParam Long orderId, @RequestParam Long id) {
        if (!wmsOutboundService.canAccessEvidence(orderId, id, getCurrentStoreId())) {
            throw new BusinessException("FILE_ACCESS_DENIED", "无权访问该文件");
        }
        return Result.success(fileUploadService.getFilePreviewUrl(id));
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
