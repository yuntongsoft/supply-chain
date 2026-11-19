package com.supplychain.module.wms.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.wms.entity.WmsInventoryLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 库存流水 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-11-18
 */
@Mapper
public interface WmsInventoryLogMapper extends BaseMapper<WmsInventoryLog> {
}
