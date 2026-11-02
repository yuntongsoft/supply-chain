package com.supplychain.module.supplier.controller.supplier;

import cn.dev33.satoken.stp.StpUtil;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.module.inquiry.dto.SupplierInquiryDTO;
import com.supplychain.module.supplier.entity.SupplierAccount;
import com.supplychain.module.supplier.service.SupplierInquiryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 供应商小程序端 - 询价单接收与查看 Controller
 *
 * <p>业务说明：
 * 1. 采购方创建询价单后，系统自动为关联供应商初始化报价记录（status = "0" 待报价）
 * 2. 供应商登录后查看分配给自己的询价单列表
 * 3. 供应商可以查看询价单详情、提交报价、查看报价状态
 * </p>
 *
 * @author supply-chain
 * @since 2026-07-08
 */
@Slf4j
@RestController
@RequestMapping("/api/supplier/inquiry")
@Tag(name = "SupplierInquiryController", description = "供应商端询价单管理")
@RequiredArgsConstructor
public class SupplierInquiryController {

    /** 供应商询价服务，负责分配给当前供应商的询价单查询与统计 */
    private final SupplierInquiryService supplierInquiryService;

    /**
     * 询价单列表
     */
    @GetMapping("/list")
    @Operation(summary = "询价单列表")
    public Result<PageResult<SupplierInquiryDTO>> list(@Valid PageParam param,
                                                      @RequestParam(required = false) String status) {
        Long supplierId = getCurrentSupplierId();
        return Result.success(supplierInquiryService.getList(param, status, supplierId));
    }

    /**
     * 询价单详情
     */
    @GetMapping("/{id}")
    @Operation(summary = "询价单详情")
    public Result<SupplierInquiryDTO> detail(@PathVariable Long id) {
        Long supplierId = getCurrentSupplierId();
        return Result.success(supplierInquiryService.getDetail(id, supplierId));
    }

    /**
     * 未读询价通知数
     */
    @GetMapping("/unread-count")
    @Operation(summary = "未读询价通知数")
    public Result<Long> unreadCount() {
        Long supplierId = getCurrentSupplierId();
        return Result.success(supplierInquiryService.getUnreadCount(supplierId));
    }

    /**
     * 询价单统计数据
     */
    @GetMapping("/stats")
    @Operation(summary = "询价单统计数据")
    public Result<Map<String, Long>> stats() {
        Long supplierId = getCurrentSupplierId();
        return Result.success(supplierInquiryService.getStats(supplierId));
    }

    /**
     * 获取当前登录供应商ID
     */
    private Long getCurrentSupplierId() {
        SupplierAccount account = (SupplierAccount) StpUtil.getTokenSession().get("account");
        if (account == null) {
            throw new BusinessException("未登录或登录已过期");
        }
        return account.getSupplierId();
    }
}