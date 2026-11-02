package com.supplychain.module.purchase.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.purchase.entity.PurchaseOrderFulfillment;
import org.apache.ibatis.annotations.Mapper;

/**
 * 采购单履约记录 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-06-05
 */
@Mapper
public interface PurchaseOrderFulfillmentMapper extends BaseMapper<PurchaseOrderFulfillment> {
}
