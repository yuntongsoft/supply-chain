package com.supplychain.module.wms.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.wms.entity.WmsStocktakeOrder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 盘点单 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-11-21
 */
@Mapper
public interface WmsStocktakeOrderMapper extends BaseMapper<WmsStocktakeOrder> {

    /**
     * 行锁读取盘点单，串行化同一张单的并发审核与作废
     */
    @Select("SELECT * FROM wms_stocktake_order WHERE id = #{id} AND deleted = 0 FOR UPDATE")
    WmsStocktakeOrder selectByIdForUpdate(@Param("id") Long id);
}
