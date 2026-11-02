package com.supplychain.module.store.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.store.dto.StorePurchaseOrderDTO;

/**
 * 门店收货记录 Service
 *
 * @author supply-chain
 * @since 2026-06-12
 */
public interface StoreReceiveService {
    
    /**
     * 查询门店收货记录列表
     * 
     * @param storeId 门店ID
     * @param param 分页参数
     * @return 收货记录分页结果
     */
    PageResult<StorePurchaseOrderDTO> getReceiveList(Long storeId, PageParam param);
}
