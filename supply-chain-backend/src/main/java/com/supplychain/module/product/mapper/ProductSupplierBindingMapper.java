package com.supplychain.module.product.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.product.entity.ProductSupplierBinding;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Delete;

/**
 * 商品-供应商绑定关系 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-06-24
 */
@Mapper
public interface ProductSupplierBindingMapper extends BaseMapper<ProductSupplierBinding> {

    /**
     * 物理删除已逻辑删除的记录（用于避免唯一约束冲突）
     *
     * @param productId 商品ID
     */
    @Delete("DELETE FROM product_supplier_binding WHERE product_id = #{productId} AND deleted = 1")
    void deletePhysical(@Param("productId") Long productId);
}
