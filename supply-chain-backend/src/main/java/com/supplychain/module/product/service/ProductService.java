package com.supplychain.module.product.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.product.dto.ProductSimpleDTO;
import com.supplychain.module.product.entity.Product;

import java.util.List;

/**
 * 商品 Service 接口
 *
 * @author supply-chain
 * @since 2026-07-01
 */
public interface ProductService {

    /**
     * 分页查询商品
     */
    PageResult<Product> page(PageParam param, Long categoryId, String keyword, String status);

    /**
     * 根据ID获取商品
     */
    Product getById(Long id);

    /**
     * 获取商品列表（门店端，简化信息）
     */
    List<ProductSimpleDTO> getProductListForStore(Long categoryId, String keyword);

    /**
     * 新增商品
     */
    void save(Product product);

    /**
     * 更新商品
     */
    void update(Product product);

    /**
     * 上架/下架
     */
    void toggleStatus(Long id);

    /**
     * 删除商品（逻辑删除）
     */
    void delete(Long id);
}
