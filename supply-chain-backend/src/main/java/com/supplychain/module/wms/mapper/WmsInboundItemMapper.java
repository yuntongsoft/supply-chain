package com.supplychain.module.wms.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.wms.entity.WmsInboundItem;
import org.apache.ibatis.annotations.Mapper;

/**
 * 入库明细 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-11-18
 */
@Mapper
public interface WmsInboundItemMapper extends BaseMapper<WmsInboundItem> {
}
