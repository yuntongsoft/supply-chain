package com.supplychain.module.store.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.purchase.dto.ReceivingRecordDTO;
import com.supplychain.module.store.dto.StorePendingReceivingDTO;
import com.supplychain.module.store.vo.StoreReceivingAbnormalVO;
import com.supplychain.module.store.vo.StoreReceivingConfirmVO;

/**
 * 门店收货 Service 接口
 *
 * @author supply-chain
 * @since 2026-06-17
 */
public interface StoreReceivingService {

    /**
     * 获取待收货列表（返回 DTO，包含商品明细）
     * @param param 分页参数
     * @param status 订单状态筛选(可选): null-全部, "4"-门店待收货, "5"-已完结
     */
    PageResult<StorePendingReceivingDTO> getPendingList(PageParam param, String status);

    /**
     * 获取历史收货记录（返回 DTO）
     */
    PageResult<ReceivingRecordDTO> getHistoryList(PageParam param, String startTime, String endTime);

    /**
     * 确认收货
     */
    void confirm(Long id, StoreReceivingConfirmVO vo);

    /**
     * 提交异常工单
     */
    void reportAbnormal(Long id, StoreReceivingAbnormalVO vo);

    /**
     * 查询采购单下全部门店收货记录（总部视角）
     */
    java.util.List<ReceivingRecordDTO> listByOrder(Long orderId);
}
