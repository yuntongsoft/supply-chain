package com.supplychain.module.wms.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.wms.entity.WmsInboundOrder;
import org.apache.ibatis.annotations.Mapper;

/**
 * 入库单 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-11-18
 */
@Mapper
public interface WmsInboundOrderMapper extends BaseMapper<WmsInboundOrder> {
}
