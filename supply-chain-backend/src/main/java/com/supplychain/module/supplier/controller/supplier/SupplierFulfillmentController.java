package com.supplychain.module.supplier.controller.supplier;

import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.module.purchase.dto.PurchaseOrderDetailDTO;
import com.supplychain.module.supplier.dto.SupplierFulfillmentDTO;
import com.supplychain.module.supplier.dto.SupplierLedgerDTO;
import com.supplychain.module.supplier.service.SupplierFulfillmentService;
import com.supplychain.module.supplier.vo.SupplierPickingVO;
import com.supplychain.module.supplier.vo.SupplierShippingVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

/**
 * 供应商小程序端-采购单履约管理 Controller
 *
 * @author supply-chain
 * @since 2026-07-07
 */
@Slf4j
@RestController
@RequestMapping("/api/supplier/fulfillment")
@Tag(name = "SupplierFulfillmentController", description = "供应商端履约管理")
@RequiredArgsConstructor
public class SupplierFulfillmentController {

    /** 供应商履约服务，负责履约单列表、配货、发货登记与台账 */
    private final SupplierFulfillmentService supplierFulfillmentService;

    @GetMapping("/list")
    @Operation(summary = "履约单列表")
    public Result<PageResult<SupplierFulfillmentDTO>> list(@Valid PageParam param,
                                                  @RequestParam(required = false) String status) {
        return Result.success(supplierFulfillmentService.getOrderList(param, status));
    }

    @GetMapping("/{id}")
    @Operation(summary = "采购单详情")
    public Result<PurchaseOrderDetailDTO> detail(@PathVariable Long id) {
        return Result.success(supplierFulfillmentService.getOrderDetail(id));
    }

    @PostMapping("/{id}/picking")
    @Operation(summary = "配货完成登记")
    @OperationLog(module = "供应商履约", operationType = "配货", description = "供应商配货完成登记，订单ID: #{#id}")
    public Result<Void> picking(@PathVariable Long id, @Valid @RequestBody SupplierPickingVO vo) {
        supplierFulfillmentService.picking(id, vo);
        log.info("供应商配货完成, orderId: {}", id);
        return Result.success();
    }

    @PostMapping("/{id}/ship")
    @Operation(summary = "发货登记")
    @OperationLog(module = "供应商履约", operationType = "发货", description = "供应商发货登记，订单ID: #{#id}")
    public Result<Void> ship(@PathVariable Long id, @Valid @RequestBody SupplierShippingVO vo) {
        supplierFulfillmentService.ship(id, vo);
        int storeCount = vo.getShipDetails() != null ? vo.getShipDetails().size() : 0;
        log.info("供应商发货登记, orderId: {}, storeCount: {}", id, storeCount);
        return Result.success();
    }

    @GetMapping("/ledger")
    @Operation(summary = "台账汇总")
    public Result<SupplierLedgerDTO> ledger() {
        return Result.success(supplierFulfillmentService.getLedger());
    }
}
