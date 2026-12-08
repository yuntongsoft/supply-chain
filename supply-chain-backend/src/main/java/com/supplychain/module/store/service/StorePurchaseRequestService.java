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
     *
     * @param rejectedUnread 为 1 时只返回门店未查看过驳回原因的单据（首页待办口径）
     */
    PageResult<PurchaseRequestDetailDTO> getList(PageParam param, String status, String keyword,
                                                 String startTime, String endTime, Integer rejectedUnread);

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

    /**
     * 门店确认已读驳回提醒，首页待办据此清零
     *
     * @param id 要货单ID
     */
    void ackRejected(Long id);
}
