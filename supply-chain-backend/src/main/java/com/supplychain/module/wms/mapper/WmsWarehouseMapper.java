package com.supplychain.module.wms.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.wms.entity.WmsWarehouse;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 仓库 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-11-18
 */
@Mapper
public interface WmsWarehouseMapper extends BaseMapper<WmsWarehouse> {

    /**
     * 按门店查门店仓，门店仓与门店一一对应
     */
    @Select("SELECT * FROM wms_warehouse WHERE store_id = #{storeId} AND deleted = 0 LIMIT 1")
    WmsWarehouse selectByStoreId(@Param("storeId") Long storeId);
}
