package com.supplychain.module.product.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.product.entity.ProductCategory;
import org.apache.ibatis.annotations.Mapper;

/**
 * 商品分类 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-06-24
 */
@Mapper
public interface ProductCategoryMapper extends BaseMapper<ProductCategory> {
}
