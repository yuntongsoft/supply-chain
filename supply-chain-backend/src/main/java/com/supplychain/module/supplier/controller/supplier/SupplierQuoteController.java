package com.supplychain.module.supplier.controller.supplier;

import cn.dev33.satoken.stp.StpUtil;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.Result;
import com.supplychain.module.file.dto.UploadFileDto;
import com.supplychain.module.inquiry.dto.QuoteDTO;
import com.supplychain.module.inquiry.entity.Quote;
import com.supplychain.module.purchase.service.PurchaseOrderAbnormalService;
import com.supplychain.module.supplier.entity.SupplierAccount;
import com.supplychain.module.file.service.FileUploadInfoService;
import com.supplychain.module.supplier.service.SupplierQuoteService;
import com.supplychain.module.supplier.vo.SupplierQuoteSubmitVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

/**
 * 供应商小程序端 - 商品报价管理 Controller
 *
 * <p>业务说明：
 * 1. 询价单创建时，系统已为所有关联供应商初始化报价记录（quote.status = "0" 待报价）
 * 2. 供应商登录后可查看自己的报价记录，填写价格信息后提交
 * 3. 提交报价后状态变更为 "1"（平台比价中），等待采购方评标
 * </p>
 *
 * @author supply-chain
 * @since 2026-07-13
 */
@Slf4j
@RestController
@RequestMapping("/api/supplier/quote")
@Tag(name = "SupplierQuoteController", description = "供应商端报价管理")
@RequiredArgsConstructor
public class SupplierQuoteController {

    /** 供应商报价服务，负责报价查询、提交与撤回 */
    private final SupplierQuoteService supplierQuoteService;

    /** 文件上传服务，用于报价素材上传与预览地址获取 */
    private final FileUploadInfoService uploadService;

    /** 采购单异常服务，用于校验异常证据的访问归属 */
    private final PurchaseOrderAbnormalService abnormalService;

    /**
     * 查看我的报价
     * 
     * @param inquiryId 询价单ID
     * @return 报价单对象（包含明细列表）
     */
    @GetMapping("/{inquiryId}/my-quote")
    @Operation(summary = "查看我的报价")
    public Result<QuoteDTO> myQuote(@PathVariable Long inquiryId) {
        Long supplierId = getCurrentSupplierId();
        QuoteDTO quote = supplierQuoteService.getMyQuote(inquiryId, supplierId);
        return Result.success(quote);
    }

    /**
     * 提交或更新报价（统一接口）
     * 
     * <p>业务逻辑：
     * 1. 校验询价单是否存在且未截止
     * 2. 检查是否已有报价记录
     * - 无记录：创建新报价（理论上不应该出现，因为询价单创建时会初始化）
     * - 有记录：更新现有报价
     * 3. 删除旧明细和素材
     * 4. 插入新明细和素材
     * 5. 更新报价单总金额和状态
     * </p>
     * 
     * @param vo 报价参数
     * @return 操作结果
     */
    @PostMapping("/submit")
    @Operation(summary = "提交报价")
    @OperationLog(module = "供应商报价", operationType = "提交报价", description = "供应商提交报价，询价单ID: #{#vo.inquiryId}")
    public Result<Void> submit(@Valid @RequestBody SupplierQuoteSubmitVO vo) {
        Long supplierId = getCurrentSupplierId();
        supplierQuoteService.submit(vo, supplierId);
        return Result.success();
    }

    /**
     * 撤回报价（截止前自助修正，撤回后可重新提交）
     */
    @PostMapping("/{inquiryId}/withdraw")
    @Operation(summary = "撤回报价")
    @OperationLog(module = "供应商报价", operationType = "撤回报价", description = "供应商撤回报价，询价单ID: #{#inquiryId}")
    public Result<Void> withdraw(@PathVariable Long inquiryId) {
        supplierQuoteService.withdraw(inquiryId, getCurrentSupplierId());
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
        Long supplierId = getCurrentSupplierId();
        boolean accessible = supplierQuoteService.canAccessMaterial(id, supplierId)
                || abnormalService.canAccessEvidence(id);
        if (!accessible) {
            throw new BusinessException("FILE_ACCESS_DENIED", "无权访问该文件");
        }
        return Result.success(uploadService.getFilePreviewUrl(id));
    }


    /**
     * 获取当前登录供应商ID
     * 
     * @return 供应商ID
     */
    private Long getCurrentSupplierId() {
        SupplierAccount account = (SupplierAccount) StpUtil.getTokenSession().get("account");
        if (account == null) {
            log.error("用户未登录或登录已过期");
            throw new BusinessException("未登录或登录已过期");
        }
        return account.getSupplierId();
    }
}
