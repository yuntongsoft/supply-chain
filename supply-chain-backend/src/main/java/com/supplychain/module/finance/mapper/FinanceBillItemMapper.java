package com.supplychain.module.finance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.finance.entity.FinanceBillItem;
import org.apache.ibatis.annotations.Mapper;

/**
 * 结算明细 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-12-10
 */
@Mapper
public interface FinanceBillItemMapper extends BaseMapper<FinanceBillItem> {
}
