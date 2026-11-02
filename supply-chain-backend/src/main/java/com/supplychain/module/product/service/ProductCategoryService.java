package com.supplychain.module.product.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.product.dto.ProductCategorySimpleDTO;
import com.supplychain.module.product.entity.ProductCategory;

import java.util.List;

/**
 * 商品分类 Service 接口
 *
 * @author supply-chain
 * @since 2026-06-30
 */
public interface ProductCategoryService {

    /**
     * 获取树形分类
     */
    List<ProductCategory> tree();

    /**
     * 获取分类列表（简化信息）
     */
    List<ProductCategorySimpleDTO> getCategoryList();

    /**
     * 分页查询分类列表（支持名称、编码查询）
     */
    PageResult<ProductCategory> page(PageParam param, String keyword);

    /**
     * 新增分类
     */
    void save(ProductCategory category);

    /**
     * 更新分类
     */
    void update(ProductCategory category);

    /**
     * 删除分类
     */
    void delete(Long id);
}
