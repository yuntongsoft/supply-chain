package com.supplychain.module.supplier.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.purchase.dto.PurchaseOrderDetailDTO;
import com.supplychain.module.supplier.dto.SupplierFulfillmentDTO;
import com.supplychain.module.supplier.dto.SupplierLedgerDTO;
import com.supplychain.module.supplier.vo.SupplierPickingVO;
import com.supplychain.module.supplier.vo.SupplierShippingVO;

/**
 * 供应商履约 Service 接口
 *
 * @author supply-chain
 * @since 2026-06-16
 */
public interface SupplierFulfillmentService {

    /**
     * 获取采购单列表（返回供应商履约单 DTO）
     */
    PageResult<SupplierFulfillmentDTO> getOrderList(PageParam param, String status);

    /**
     * 获取采购单详情
     */
    PurchaseOrderDetailDTO getOrderDetail(Long id);

    /**
     * 配货完成登记
     */
    void picking(Long id, SupplierPickingVO vo);

    /**
     * 发货登记
     */
    void ship(Long id, SupplierShippingVO vo);

    /**
     * 获取台账汇总
     */
    SupplierLedgerDTO getLedger();
}
