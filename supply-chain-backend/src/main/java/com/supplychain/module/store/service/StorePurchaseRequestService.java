package com.supplychain.module.store.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.purchase.dto.PurchaseRequestDetailDTO;
import com.supplychain.module.store.vo.StorePurchaseRequestCreateVO;

/**
 * 门店要货单 Service 接口
 *
 * @author supply-chain
 * @since 2026-06-17
 */
public interface StorePurchaseRequestService {

    /**
     * 创建要货单
     */
    void create(StorePurchaseRequestCreateVO vo);

    /**
     * 获取要货单列表（返回 DTO）
     */
    PageResult<PurchaseRequestDetailDTO> getList(PageParam param, String status, String keyword, String startTime, String endTime);

    /**
     * 获取要货单详情（返回 DTO）
     */
    PurchaseRequestDetailDTO getDetail(Long id);

    /**
     * 管理后台获取门店要货记录列表
     *
     * @param storeId 门店ID
     * @param param   分页参数
     * @return 要货单列表
     */
    PageResult<PurchaseRequestDetailDTO> getListForAdmin(Long storeId, PageParam param);

    /**
     * 管理后台获取要货单详情（不校验门店归属）
     *
     * @param id 要货单ID
     * @return 要货单详情
     */
    PurchaseRequestDetailDTO getDetailForAdmin(Long id);

    /**
     * 撤回待审核要货单
     *
     * @param id 要货单ID
     */
    void withdraw(Long id);
}
