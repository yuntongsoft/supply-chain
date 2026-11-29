package com.supplychain.module.sales.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.sales.entity.SaleOrder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 销售单 Mapper
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@Mapper
public interface SaleOrderMapper extends BaseMapper<SaleOrder> {

    /**
     * 行锁读取销售单，串行化同一张单的并发退货与作废
     */
    @Select("SELECT * FROM sale_order WHERE id = #{id} AND deleted = 0 FOR UPDATE")
    SaleOrder selectByIdForUpdate(@Param("id") Long id);
}
