package com.supplychain.module.purchase.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.purchase.entity.ReplenishmentPolicy;
import org.apache.ibatis.annotations.Mapper;

/**
 * 补货策略 Mapper
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Mapper
public interface ReplenishmentPolicyMapper extends BaseMapper<ReplenishmentPolicy> {
}
