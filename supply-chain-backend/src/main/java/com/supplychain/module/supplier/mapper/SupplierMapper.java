package com.supplychain.module.supplier.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.supplier.entity.Supplier;
import org.apache.ibatis.annotations.Mapper;

/**
 * 供应商 Mapper 接口
 */
@Mapper
public interface SupplierMapper extends BaseMapper<Supplier> {
}
