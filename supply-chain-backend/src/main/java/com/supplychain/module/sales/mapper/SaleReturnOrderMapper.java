package com.supplychain.module.sales.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.sales.entity.SaleReturnOrder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 销售退货单 Mapper
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@Mapper
public interface SaleReturnOrderMapper extends BaseMapper<SaleReturnOrder> {

    /**
     * 行锁读取退货单，串行化同一张单的并发作废
     */
    @Select("SELECT * FROM sale_return_order WHERE id = #{id} AND deleted = 0 FOR UPDATE")
    SaleReturnOrder selectByIdForUpdate(@Param("id") Long id);
}
