package com.supplychain.module.wms.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.wms.dto.WmsInboundOrderDTO;
import com.supplychain.module.wms.vo.WmsInboundQueryVO;

/**
 * 入库单查询 Service
 *
 * @author supply-chain
 * @since 2026-11-18
 */
public interface WmsInboundService {

    /**
     * 分页查询入库单
     *
     * @param param 分页参数
     * @param query 过滤条件
     * @return 入库单分页结果
     */
    PageResult<WmsInboundOrderDTO> pageInbound(PageParam param, WmsInboundQueryVO query);

    /**
     * 入库单详情
     *
     * @param id 入库单ID
     * @param storeId 门店ID，非空时校验单据归属，防止门店越权查看他店入库单
     * @return 入库单及明细
     */
    WmsInboundOrderDTO detail(Long id, Long storeId);

    /**
     * 作废已入库的入库单，按合格入库数量写「入库作废回滚」流水；
     * 库存已被出库或占用于在途时冲销失败，整笔回滚。
     * 调拨入库的数量随调拨单入账，单据级作废会破坏凭证与在途的对应关系，统一走调拨单处理
     *
     * @param id 入库单ID
     */
    void cancel(Long id);
}
