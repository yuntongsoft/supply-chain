package com.supplychain.module.wms.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.wms.dto.WmsTransferOrderDTO;
import com.supplychain.module.wms.dto.WmsTransferStoreOptionDTO;
import com.supplychain.module.wms.vo.WmsTransferAuditVO;
import com.supplychain.module.wms.vo.WmsTransferQueryVO;
import com.supplychain.module.wms.vo.WmsTransferReceiveVO;
import com.supplychain.module.wms.vo.WmsTransferSaveVO;

import java.util.List;

/**
 * 门店调拨 Service 接口
 *
 * @author supply-chain
 * @since 2026-11-23
 */
public interface WmsTransferService {

    /**
     * 分页查询调拨单
     *
     * @param param        分页参数
     * @param query        过滤条件
     * @param scopeStoreId 门店ID，非空时只返回调出或调入涉及该门店的单据
     * @return 调拨单分页结果
     */
    PageResult<WmsTransferOrderDTO> pageTransfer(PageParam param, WmsTransferQueryVO query, Long scopeStoreId);

    /**
     * 调拨单详情
     *
     * @param id      调拨单ID
     * @param storeId 门店ID，非空时校验该门店是调出方或调入方，防止越权查看
     * @return 调拨单及明细
     */
    WmsTransferOrderDTO detail(Long id, Long storeId);

    /**
     * 登记调拨单，单据进入待审核，库存此时不动
     *
     * @param saveVO      调拨单入参
     * @param fromStoreId 门店端登录的门店ID，非空时覆盖入参作为调出门店；管理端传 null 表示按入参登记
     * @return 调拨单ID
     */
    Long create(WmsTransferSaveVO saveVO, Long fromStoreId);

    /**
     * 审核调拨单：通过则两侧入账并生成出库/入库单，驳回则只改状态
     *
     * @param id      调拨单ID
     * @param auditVO 审核结果与意见
     */
    void audit(Long id, WmsTransferAuditVO auditVO);

    /**
     * 调入店确认收货：释放在途占用，入库单转为已入库
     *
     * @param id        调拨单ID
     * @param receiveVO 收货备注
     * @param storeId   当前登录门店ID，必须与调入门店一致
     */
    void receive(Long id, WmsTransferReceiveVO receiveVO, Long storeId);

    /**
     * 作废待审核的调拨单，门店撤回与总部作废共用
     *
     * @param id      调拨单ID
     * @param storeId 门店ID，非空时必须是调出门店
     */
    void cancel(Long id, Long storeId);

    /**
     * 门店端可选的调入门店：启用状态且不是本店
     *
     * @param storeId 当前门店ID
     * @return 可选门店列表
     */
    List<WmsTransferStoreOptionDTO> transferTargetStores(Long storeId);
}
