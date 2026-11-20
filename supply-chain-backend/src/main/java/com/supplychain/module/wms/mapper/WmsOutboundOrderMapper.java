package com.supplychain.module.wms.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.wms.entity.WmsOutboundOrder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 出库单 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-11-19
 */
@Mapper
public interface WmsOutboundOrderMapper extends BaseMapper<WmsOutboundOrder> {

    /**
     * 行锁读取出库单，串行化同一张单的并发审核与作废
     */
    @Select("SELECT * FROM wms_outbound_order WHERE id = #{id} AND deleted = 0 FOR UPDATE")
    WmsOutboundOrder selectByIdForUpdate(@Param("id") Long id);
}
