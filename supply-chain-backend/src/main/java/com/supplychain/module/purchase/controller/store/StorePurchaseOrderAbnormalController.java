package com.supplychain.module.purchase.controller.store;

import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.purchase.dto.PurchaseOrderAbnormalDTO;
import com.supplychain.module.file.dto.UploadFileDto;
import com.supplychain.module.file.service.FileUploadInfoService;
import com.supplychain.module.purchase.service.PurchaseOrderAbnormalService;
import com.supplychain.module.purchase.vo.StoreAbnormalSubmitVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

/**
 * 门店小程序 - 采购单异常管理 Controller
 *
 * @author supply-chain
 * @since 2026-07-03
 */
@Slf4j
@RestController
@RequestMapping("/api/store/purchase-order-abnormal")
@Tag(name = "StorePurchaseOrderAbnormalController", description = "门店小程序-采购单异常管理")
@RequiredArgsConstructor
public class StorePurchaseOrderAbnormalController {

    /**
     * 采购单异常服务，提供异常提交、查询与门店统计
     */
    private final PurchaseOrderAbnormalService abnormalService;

    /**
     * 文件上传服务，用于上传异常佐证素材
     */
    private final FileUploadInfoService uploadService;

    @PostMapping("/submit/{orderId}")
    @Operation(summary = "门店提交异常工单")
    @OperationLog(module = "门店异常", operationType = "新增", description = "门店提交异常工单，订单ID: #{#orderId}")
    public Result<Void> submit(@PathVariable Long orderId,
                               @Valid @RequestBody StoreAbnormalSubmitVO vo) {
        abnormalService.submitAbnormal(orderId, vo);
        return Result.success();
    }

    /**
     * 上传报价素材（
     *
     * @param file
     * @return
     * @throws IOException
     */
    @PostMapping("/material/upload")
    @Operation(summary = "上传报价素材")
    public Result<UploadFileDto> uploadMaterial(@RequestPart("file") MultipartFile file) throws IOException {
        return Result.success(uploadService.upload(file));
    }

    /**
     * 获取文件预览地址(流量会经过后端)
     * @param id
     * @return
     */
    @Operation(summary = "获取文件预览地址(流量会经过后端)")
    @GetMapping("/material/getFilePreviewUrl")
    public Result<String> getFilePreviewUrl(Long id) {
        if (!abnormalService.canAccessEvidence(id)) {
            throw new BusinessException("FILE_ACCESS_DENIED", "无权访问该文件");
        }
        return Result.success(uploadService.getFilePreviewUrl(id));
    }

    @GetMapping("/my-list")
    @Operation(summary = "我的异常列表（当前门店）")
    public Result<PageResult<PurchaseOrderAbnormalDTO>> myList(@Valid PageParam param,
                                                               @RequestParam(required = false) Integer abnormalStatus) {
        // 从 Session 获取当前门店ID，查询该门店的异常
        return Result.success(abnormalService.pageByStore(param, abnormalStatus));
    }

    @GetMapping("/{id}")
    @Operation(summary = "异常详情")
    public Result<PurchaseOrderAbnormalDTO> detail(@PathVariable Long id) {
        return Result.success(abnormalService.getStoreDetail(id));
    }

    @GetMapping("/order/{orderId}")
    @Operation(summary = "查询采购单的异常记录")
    public Result<List<PurchaseOrderAbnormalDTO>> getByOrderId(@PathVariable Long orderId) {
        return Result.success(abnormalService.getStoreByOrderId(orderId));
    }

    @GetMapping("/stats")
    @Operation(summary = "获取门店异常统计数据（按状态分组）")
    public Result<Object> getStats() {
        return Result.success(abnormalService.getStoreStats());
    }
}
