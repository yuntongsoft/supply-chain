package com.supplychain.module.wms.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.wms.dto.WmsOutboundAuditDTO;
import com.supplychain.module.wms.dto.WmsOutboundOrderDTO;
import com.supplychain.module.wms.dto.WmsOutboundSaveDTO;
import com.supplychain.module.wms.vo.WmsOutboundQueryVO;

/**
 * 出库单 Service 接口
 *
 * @author supply-chain
 * @since 2026-11-19
 */
public interface WmsOutboundService {

    /**
     * 分页查询出库单
     *
     * @param param 分页参数
     * @param query 过滤条件
     * @return 出库单分页结果
     */
    PageResult<WmsOutboundOrderDTO> pageOutbound(PageParam param, WmsOutboundQueryVO query);

    /**
     * 出库单详情
     *
     * @param id      出库单ID
     * @param storeId 门店ID，非空时校验单据归属，防止门店越权查看他店出库单
     * @return 出库单及明细
     */
    WmsOutboundOrderDTO detail(Long id, Long storeId);

    /**
     * 登记出库申请，单据进入待审核，库存此时不动
     *
     * @param saveDTO 出库单入参
     * @param storeId 门店ID，门店端由登录态传入并覆盖入参；管理端传 null 表示按入参门店登记
     * @return 出库单ID
     */
    Long create(WmsOutboundSaveDTO saveDTO, Long storeId);

    /**
     * 审核出库单：通过则按明细扣减库存并置为已出库，驳回则只改状态
     *
     * @param id       出库单ID
     * @param auditDTO 审核结果与意见
     */
    void audit(Long id, WmsOutboundAuditDTO auditDTO);

    /**
     * 作废待审核的出库单，门店撤回与总部作废共用；已出库单据不在此出口，需走新增流水冲销
     *
     * @param id      出库单ID
     * @param storeId 门店ID，门店端非空时校验单据归属
     */
    void cancel(Long id, Long storeId);

    /**
     * 凭证文件归属校验：文件必须登记在该门店的出库单上，避免门店用文件ID试探他店凭证
     *
     * @param fileId  文件ID
     * @param storeId 门店ID
     * @return 是否允许预览
     */
    boolean canAccessEvidence(Long fileId, Long storeId);
}
