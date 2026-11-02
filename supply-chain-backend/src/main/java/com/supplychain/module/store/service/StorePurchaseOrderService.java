package com.supplychain.module.store.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.store.dto.StorePurchaseOrderDTO;
import com.supplychain.module.store.dto.StorePurchaseOrderStatisticsDTO;

/**
 * 门店采购单 Service
 *
 * @author supply-chain
 * @since 2026-06-15
 */
public interface StorePurchaseOrderService {

    /**
     * 查询门店采购单列表
     *
     * @param storeId 门店ID
     * @param param 分页参数
     * @param status 状态筛选（可选）
     * @param keyword 关键词搜索（可选）
     * @return 采购单分页结果
     */
    PageResult<StorePurchaseOrderDTO> getOrderList(Long storeId, PageParam param, String status, String keyword);

    /**
     * 查询采购单详情
     *
     * @param orderId 采购单ID
     * @param storeId 门店ID（用于权限校验）
     * @return 采购单详情
     */
    StorePurchaseOrderDTO getOrderDetail(Long orderId, Long storeId);

    /**
     * 获取采购单统计数据
     *
     * @param storeId 门店ID
     * @return 统计结果
     */
    StorePurchaseOrderStatisticsDTO getStatistics(Long storeId);
}
