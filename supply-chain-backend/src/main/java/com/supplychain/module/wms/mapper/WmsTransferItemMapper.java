package com.supplychain.module.wms.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.wms.entity.WmsTransferItem;
import org.apache.ibatis.annotations.Mapper;

/**
 * 调拨明细 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-11-23
 */
@Mapper
public interface WmsTransferItemMapper extends BaseMapper<WmsTransferItem> {
}
