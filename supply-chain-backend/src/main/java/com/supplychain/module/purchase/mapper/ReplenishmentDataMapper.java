package com.supplychain.module.purchase.mapper;

import com.supplychain.module.purchase.dto.ReplenishmentDailyRowDTO;
import com.supplychain.module.purchase.dto.ReplenishmentFirstSaleRowDTO;
import com.supplychain.module.purchase.dto.ReplenishmentLeadRowDTO;
import com.supplychain.module.purchase.dto.ReplenishmentPendingRowDTO;
import com.supplychain.module.purchase.dto.ReplenishmentQtyRowDTO;
import com.supplychain.module.purchase.dto.ReplenishmentReceivedRowDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 补货建议的取数入口：只做原始行查询，累计与取整口径统一在
 * {@link com.supplychain.module.purchase.support.ReplenishmentDemandSupport} 里，
 * 单测才能覆盖多次收货、退货冲减这类跨行规则
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Mapper
public interface ReplenishmentDataMapper {

    /**
     * 期间日净需求（销售为正、退货为负），只取生效单据
     *
     * @param startTime    回溯起点（含）
     * @param endExclusive 截止时间（不含），为截止日的次日零点
     */
    List<ReplenishmentDailyRowDTO> selectDailyNetQty(@Param("startTime") LocalDateTime startTime,
                                                     @Param("endExclusive") LocalDateTime endExclusive);

    /** 门店商品库存可用量 = quantity − locked_qty */
    List<ReplenishmentQtyRowDTO> selectAvailableQty();

    /**
     * 未完结采购明细的收货行，未收过货的明细 actualQty 为空。
     * 同一 orderItemId 可能有多行，调用方必须累计后再算待到货
     */
    List<ReplenishmentPendingRowDTO> selectOpenOrderReceipts();

    /** 期间收货明细，破损数量是实收里不可销售的部分 */
    List<ReplenishmentReceivedRowDTO> selectReceivedRows(@Param("startTime") LocalDateTime startTime);

    /** 门店商品首次销售日期，用来判断历史是否够 14 天 */
    List<ReplenishmentFirstSaleRowDTO> selectFirstSaleDates();

    /** 历史供货周期样本：同单同店取最早发货时间到收货时间的天数，脏值在 SQL 侧剔除 */
    List<ReplenishmentLeadRowDTO> selectLeadTimeSamples();
}
