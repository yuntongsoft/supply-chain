package com.supplychain.module.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.system.entity.AiTaskLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * AI 调用审计 Mapper，写入一律经 common/ai 的 AiTaskLedger
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Mapper
public interface AiTaskLogMapper extends BaseMapper<AiTaskLog> {
}
