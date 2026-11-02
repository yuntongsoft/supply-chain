package com.supplychain.module.product.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.product.entity.Product;
import org.apache.ibatis.annotations.Mapper;

/**
 * 商品 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-06-22
 */
@Mapper
public interface ProductMapper extends BaseMapper<Product> {
}
