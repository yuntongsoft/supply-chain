package com.supplychain.module.wms.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.wms.entity.WmsTransferOrder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 调拨单 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-11-23
 */
@Mapper
public interface WmsTransferOrderMapper extends BaseMapper<WmsTransferOrder> {

    /**
     * 行锁读取调拨单，串行化同一张单的并发审核、收货与作废
     */
    @Select("SELECT * FROM wms_transfer_order WHERE id = #{id} AND deleted = 0 FOR UPDATE")
    WmsTransferOrder selectByIdForUpdate(@Param("id") Long id);
}
