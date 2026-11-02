package com.supplychain.module.purchase.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.purchase.entity.DemandAggregate;
import org.apache.ibatis.annotations.Mapper;

/**
 * 需求汇总 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-06-11
 */
@Mapper
public interface DemandAggregateMapper extends BaseMapper<DemandAggregate> {
}
