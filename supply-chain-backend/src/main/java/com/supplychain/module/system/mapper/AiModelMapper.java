package com.supplychain.module.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.system.entity.AiModel;
import org.apache.ibatis.annotations.Mapper;

/**
 * AI 模型注册表 Mapper
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Mapper
public interface AiModelMapper extends BaseMapper<AiModel> {
}
