package com.supplychain.module.finance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.finance.entity.FinanceBill;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 结算单 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-12-10
 */
@Mapper
public interface FinanceBillMapper extends BaseMapper<FinanceBill> {

    /**
     * 行锁读取结算单，串行化同一张单的并发确认与作废
     */
    @Select("SELECT * FROM finance_bill WHERE id = #{id} AND deleted = 0 FOR UPDATE")
    FinanceBill selectByIdForUpdate(@Param("id") Long id);
}
