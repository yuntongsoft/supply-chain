package com.supplychain.module.finance.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.finance.dto.LedgerEntryDTO;
import com.supplychain.module.finance.dto.PayableAgingDTO;
import com.supplychain.module.finance.dto.SupplierPayableDTO;
import com.supplychain.module.finance.vo.LedgerEntryQueryVO;
import com.supplychain.module.finance.vo.PayableQueryVO;

/**
 * 应付台账 Service 接口：读取面全部来自 ledger_entry
 *
 * @author supply-chain
 * @since 2026-12-10
 */
public interface PayableLedgerService {

    /**
     * 按供应商汇总四个投影并附账龄；余额是时点数，不按期间切片
     *
     * @param param 分页参数
     * @param query 过滤条件
     * @return 供应商应付汇总分页
     */
    PageResult<SupplierPayableDTO> pagePayable(PageParam param, PayableQueryVO query);

    /**
     * 同一过滤条件下的账龄分布，与分页列表共用一次聚合口径
     *
     * @param query 过滤条件
     * @return 账龄合计
     */
    PayableAgingDTO summarizeAging(PayableQueryVO query);

    /**
     * 往来流水分页，业务日期区间即归期区间
     *
     * @param param 分页参数
     * @param query 过滤条件
     * @return 台账行分页
     */
    PageResult<LedgerEntryDTO> pageEntry(PageParam param, LedgerEntryQueryVO query);
}
