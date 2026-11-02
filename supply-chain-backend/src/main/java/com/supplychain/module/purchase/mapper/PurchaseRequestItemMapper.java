package com.supplychain.module.purchase.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.purchase.entity.PurchaseRequestItem;
import org.apache.ibatis.annotations.Mapper;

/**
 * 要货单明细 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-06-12
 */
@Mapper
public interface PurchaseRequestItemMapper extends BaseMapper<PurchaseRequestItem> {
}
