package com.supplychain.module.wms.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.wms.entity.WmsInboundOrder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 入库单 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-11-18
 */
@Mapper
public interface WmsInboundOrderMapper extends BaseMapper<WmsInboundOrder> {

    /**
     * 行锁读取入库单，串行化同一张单的并发作废
     */
    @Select("SELECT * FROM wms_inbound_order WHERE id = #{id} AND deleted = 0 FOR UPDATE")
    WmsInboundOrder selectByIdForUpdate(@Param("id") Long id);
}
