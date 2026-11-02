package com.supplychain.module.store.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.store.dto.StoreStatisticsDTO;
import com.supplychain.module.store.entity.Store;

/**
 * 门店 Service 接口
 *
 * @author supply-chain
 * @since 2026-06-17
 */
public interface StoreService {

    /**
     * 分页查询门店
     */
    PageResult<Store> page(PageParam param, String keyword, String region, String level, Integer status);

    /**
     * 根据ID获取门店
     */
    Store getById(Long id);

    /**
     * 新增门店
     */
    void save(Store store);

    /**
     * 更新门店
     */
    void update(Store store);

    /**
     * 更新门店状态
     */
    void updateStatus(Long id, String status);

    /**
     * 获取门店统计数据
     */
    StoreStatisticsDTO getStatistics(Long storeId);

    /**
     * 删除门店（需先检查关联数据）
     */
    void delete(Long id);
}
