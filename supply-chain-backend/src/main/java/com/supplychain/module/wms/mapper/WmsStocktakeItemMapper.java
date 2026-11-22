package com.supplychain.module.wms.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.wms.entity.WmsStocktakeItem;
import org.apache.ibatis.annotations.Mapper;

/**
 * 盘点明细 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-11-21
 */
@Mapper
public interface WmsStocktakeItemMapper extends BaseMapper<WmsStocktakeItem> {
}
