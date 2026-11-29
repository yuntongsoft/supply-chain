package com.supplychain.module.sales.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.sales.dto.SaleReturnDTO;
import com.supplychain.module.sales.vo.SaleReturnQueryVO;
import com.supplychain.module.sales.vo.SaleReturnSaveVO;

/**
 * 销售退货服务：按原销售明细冲减收入与成本，库存按原成本回补
 *
 * @author supply-chain
 * @since 2026-11-29
 */
public interface SaleReturnService {

    PageResult<SaleReturnDTO> pageReturns(PageParam param, SaleReturnQueryVO query);

    SaleReturnDTO detail(Long id, Long storeId);

    Long create(SaleReturnSaveVO saveVO, Long storeId);

    /**
     * 作废退货单：仅限当日或次日，退回的货重新出库
     */
    void cancel(Long id, Long storeId);
}
