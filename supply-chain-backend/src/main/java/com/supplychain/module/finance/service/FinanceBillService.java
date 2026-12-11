package com.supplychain.module.finance.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.finance.dto.FinanceBillDTO;
import com.supplychain.module.finance.vo.FinanceBillAuditVO;
import com.supplychain.module.finance.vo.FinanceBillQueryVO;
import com.supplychain.module.finance.vo.FinanceBillSaveVO;

/**
 * 结算单 Service 接口：发票登记与付款登记共用一条链
 *
 * @author supply-chain
 * @since 2026-12-10
 */
public interface FinanceBillService {

    /**
     * 分页查询结算单
     *
     * @param param 分页参数
     * @param query 过滤条件
     * @return 结算单分页结果
     */
    PageResult<FinanceBillDTO> pageBill(PageParam param, FinanceBillQueryVO query);

    /**
     * 结算单详情
     *
     * @param id 结算单ID
     * @return 结算单及明细
     */
    FinanceBillDTO detail(Long id);

    /**
     * 登记结算单，状态为待审核，此时不写台账
     *
     * @param saveVO 结算单入参
     * @return 结算单ID
     */
    Long create(FinanceBillSaveVO saveVO);

    /**
     * 审核结算单：确认则按明细逐行写发票或付款分录并回写台账行ID，驳回只改状态
     *
     * @param id      结算单ID
     * @param auditVO 审核结果与意见
     */
    void audit(Long id, FinanceBillAuditVO auditVO);

    /**
     * 作废结算单：已确认单按明细写「结算单作废回滚」反向行，待审核与已驳回单没有分录只改状态
     *
     * @param id 结算单ID
     */
    void cancel(Long id);
}
