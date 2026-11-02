package com.supplychain.module.store.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.store.entity.StoreAccount;
import org.apache.ibatis.annotations.Mapper;

/**
 * 门店账号 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-06-05
 */
@Mapper
public interface StoreAccountMapper extends BaseMapper<StoreAccount> {
}
