package com.supplychain.module.purchase.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.purchase.entity.ReplenishmentSuggestion;
import org.apache.ibatis.annotations.Mapper;

/**
 * 补货建议 Mapper
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Mapper
public interface ReplenishmentSuggestionMapper extends BaseMapper<ReplenishmentSuggestion> {
}
