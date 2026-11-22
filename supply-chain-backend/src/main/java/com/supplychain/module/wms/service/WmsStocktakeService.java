package com.supplychain.module.wms.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.wms.vo.WmsStocktakeAuditVO;
import com.supplychain.module.wms.dto.WmsStocktakeOrderDTO;
import com.supplychain.module.wms.vo.WmsStocktakeSaveVO;
import com.supplychain.module.wms.vo.WmsStocktakeQueryVO;

/**
 * 盘点单 Service 接口
 *
 * @author supply-chain
 * @since 2026-11-21
 */
public interface WmsStocktakeService {

    /**
     * 分页查询盘点单
     *
     * @param param 分页参数
     * @param query 过滤条件
     * @return 盘点单分页结果
     */
    PageResult<WmsStocktakeOrderDTO> pageStocktake(PageParam param, WmsStocktakeQueryVO query);

    /**
     * 盘点单详情
     *
     * @param id      盘点单ID
     * @param storeId 门店ID，非空时校验单据归属，防止门店越权查看他店盘点单
     * @return 盘点单及明细
     */
    WmsStocktakeOrderDTO detail(Long id, Long storeId);

    /**
     * 登记盘点单，单据进入待审核，库存此时不动
     *
     * @param saveVO 盘点单入参
     * @param storeId 门店ID，门店端由登录态传入并覆盖入参；管理端传 null 表示按入参门店登记
     * @return 盘点单ID
     */
    Long create(WmsStocktakeSaveVO saveVO, Long storeId);

    /**
     * 审核盘点单：通过则按审核时的实时库存调整账存并生成盘盈盘亏流水，驳回则只改状态
     *
     * @param id       盘点单ID
     * @param auditVO 审核结果与意见
     */
    void audit(Long id, WmsStocktakeAuditVO auditVO);

    /**
     * 作废待审核的盘点单，门店撤回与总部作废共用；已生效单据不在此出口，需重新盘点冲回
     *
     * @param id      盘点单ID
     * @param storeId 门店ID，门店端非空时校验单据归属
     */
    void cancel(Long id, Long storeId);
}
