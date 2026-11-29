package com.supplychain.module.sales.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.sales.entity.SaleOrderItem;
import org.apache.ibatis.annotations.Mapper;

/**
 * 销售明细 Mapper
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@Mapper
public interface SaleOrderItemMapper extends BaseMapper<SaleOrderItem> {
}
