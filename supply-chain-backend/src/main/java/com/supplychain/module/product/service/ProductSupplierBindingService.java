package com.supplychain.module.product.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.product.dto.ProductBindingListDTO;
import com.supplychain.module.product.dto.ProductSupplierBindingDTO;

import java.util.List;

/**
 * 商品-供应商绑定 Service 接口
 *
 * @author supply-chain
 * @since 2026-07-06
 */
public interface ProductSupplierBindingService {

    /**
     * 获取商品绑定列表（分页）
     */
    PageResult<ProductBindingListDTO> getBindingList(PageParam param, Long categoryId, String keyword);

    /**
     * 根据商品ID获取绑定列表（带供应商信息）
     */
    List<ProductSupplierBindingDTO> getByProductId(Long productId);

    /**
     * 保存/更新绑定关系
     */
    void saveBinding(Long productId, List<ProductSupplierBindingDTO> bindings);

    /**
     * 解绑所有供应商
     */
    void unbindAll(Long productId);
}
