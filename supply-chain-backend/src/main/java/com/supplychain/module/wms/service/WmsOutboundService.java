package com.supplychain.module.wms.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.wms.vo.WmsOutboundAuditVO;
import com.supplychain.module.wms.dto.WmsOutboundOrderDTO;
import com.supplychain.module.wms.vo.WmsOutboundSaveVO;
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
     * @param saveVO 出库单入参
     * @param storeId 门店ID，门店端由登录态传入并覆盖入参；管理端传 null 表示按入参门店登记
     * @return 出库单ID
     */
    Long create(WmsOutboundSaveVO saveVO, Long storeId);

    /**
     * 审核出库单：通过则按明细扣减库存并置为已出库，驳回则只改状态
     *
     * @param id       出库单ID
     * @param auditVO 审核结果与意见
     */
    void audit(Long id, WmsOutboundAuditVO auditVO);

    /**
     * 作废出库单：待审核单据只改状态，已出库单据按明细写「出库作废回滚」流水把库存加回。
     * 门店端只能撤回待审核申请，已出库单据由总部作废；调拨生成的凭证统一走调拨单处理
     *
     * @param id      出库单ID
     * @param storeId 门店ID，门店端非空时校验单据归属
     */
    void cancel(Long id, Long storeId);

    /**
     * 凭证文件归属校验：文件必须登记在本门店该张出库单的凭证里，避免按文件ID枚举他单或他店凭证
     *
     * @param orderId 出库单ID
     * @param fileId  文件ID
     * @param storeId 门店ID
     * @return 是否允许预览
     */
    boolean canAccessEvidence(Long orderId, Long fileId, Long storeId);
}
