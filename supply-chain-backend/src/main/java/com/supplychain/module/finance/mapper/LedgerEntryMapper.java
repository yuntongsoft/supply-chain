package com.supplychain.module.finance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.finance.dto.StatementOrderLineDTO;
import com.supplychain.module.finance.dto.SupplierPayableDTO;
import com.supplychain.module.finance.entity.LedgerEntry;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.util.List;

/**
 * 往来台账流水 Mapper 接口
 * 本表的写入只经 LedgerSupport，业务 Service 不得直接 insert 或 update
 *
 * @author supply-chain
 * @since 2026-12-10
 */
@Mapper
public interface LedgerEntryMapper extends BaseMapper<LedgerEntry> {

    /**
     * 按供应商分桶四个投影，读取面只出合计，账龄由付款先进先出后再算。
     * 名称过滤不在这里做：台账行上的 party_name 是入账那一刻的快照，供应商改名后按新名搜应当命中，
     * 出参名称与筛选都由 service 侧的 supplier 现值统一回答
     *
     * @param supplierId  供应商ID，为空查全部
     * @param onlyUnpaid  为真时只留还有未付余额的供应商
     * @return 供应商应付汇总列表，按未付款倒序
     */
    List<SupplierPayableDTO> selectSupplierPayable(@Param("supplierId") Long supplierId,
                                                  @Param("onlyUnpaid") boolean onlyUnpaid);

    /**
     * 单个供应商在某业务日期区间内的四投影，期初/本期/全量共用这一条
     *
     * @param supplierId 供应商ID
     * @param startDate  业务日期起，为空不设下界
     * @param endDate    业务日期止，为空不设上界
     * @return 该区间的合计，无分录时返回 null
     */
    SupplierPayableDTO selectSupplierTotals(@Param("supplierId") Long supplierId,
                                           @Param("startDate") LocalDate startDate,
                                           @Param("endDate") LocalDate endDate);

    /**
     * 对账单明细：截至期末按采购单聚合的四投影。
     * 行集按「期末之前有分录」取，不按本期是否动销裁剪——期初就挂着余额的单必须留在对账单里，
     * 否则各行合计回不到表头；本期动销由 periodEntryCount 单独表达
     *
     * @param supplierId 供应商ID
     * @param startDate  动销期间起，只影响 periodEntryCount，不裁剪行集
     * @param endDate    期末（含），也是余额的截止日
     * @return 对账单行
     */
    List<StatementOrderLineDTO> selectStatementLines(@Param("supplierId") Long supplierId,
                                                    @Param("startDate") LocalDate startDate,
                                                    @Param("endDate") LocalDate endDate);
}
