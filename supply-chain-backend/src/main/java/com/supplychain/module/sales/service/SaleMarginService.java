package com.supplychain.module.sales.service;

import com.supplychain.module.sales.dto.SaleMarginReportDTO;
import com.supplychain.module.sales.vo.SaleMarginQueryVO;

/**
 * 毛利报表服务
 *
 * @author supply-chain
 * @since 2026-11-29
 */
public interface SaleMarginService {

    /**
     * 按业务时间统计期间销售、退货与对应成本快照
     *
     * @param query 门店、商品关键字与业务时间范围
     * @return 汇总合计与门店商品明细
     */
    SaleMarginReportDTO report(SaleMarginQueryVO query);
}
