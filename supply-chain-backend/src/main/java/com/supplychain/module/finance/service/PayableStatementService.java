package com.supplychain.module.finance.service;

import com.supplychain.module.finance.dto.PayableStatementDTO;
import com.supplychain.module.finance.vo.PayableStatementQueryVO;

import java.io.OutputStream;

/**
 * 供应商对账单 Service 接口
 *
 * @author supply-chain
 * @since 2026-12-10
 */
public interface PayableStatementService {

    /**
     * 对账单：期间流量 + 截至期末的四投影 + 按采购单的差额明细
     *
     * @param query 供应商与期间
     * @return 对账单
     */
    PayableStatementDTO statement(PayableStatementQueryVO query);

    /**
     * 导出对账单 Excel
     *
     * @param query        供应商与期间
     * @param outputStream 输出流
     */
    void export(PayableStatementQueryVO query, OutputStream outputStream);
}
