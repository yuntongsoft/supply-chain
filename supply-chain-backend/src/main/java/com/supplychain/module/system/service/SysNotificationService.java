package com.supplychain.module.system.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.system.vo.AdminSendNoticeVO;
import com.supplychain.module.system.entity.SysNotification;

import java.util.List;

/**
 * 系统通知 Service 接口
 *
 * @author supply-chain
 * @since 2026-06-02
 */
public interface SysNotificationService {

    /**
     * 分页查询消息列表
     */
    PageResult<SysNotification> page(PageParam param, String receiverType, Long receiverId, String notifyType, 
                                      Boolean unreadOnly, String keyword, String isRead);

    /**
     * 未读消息数：与消息列表的未读标记同一口径，供小程序端角标使用
     *
     * @param receiverType 接收者类型：0 门店、1 供应商、2 管理员
     * @param receiverId 接收者账号ID
     */
    Long countUnread(String receiverType, Long receiverId);

    /**
     * 批量发送消息
     */
    void sendBatch(List<SysNotification> notifications);

    /**
     * 标记已读
     */
    void markRead(Long id, Long receiverId);

    /**
     * 全部标记已读
     */
    void markAllRead(Long receiverId, String receiverType);

    /**
     * 管理后台按筛选条件全部标记已读
     *
     * @return 本次标记为已读的消息条数
     */
    int markAllReadByFilter(String receiverType, String notifyType, String keyword);

    // 业务通知便捷方法

    /** 要货申请提交 → 通知管理员 */
    void notifyRequestSubmitted(Long storeId, String storeName, String requestNo, int itemCount);

    /** 要货审核通过 → 通知门店 */
    void notifyRequestApproved(Long storeId, String requestNo);

    /** 要货审核驳回 → 通知门店 */
    void notifyRequestRejected(Long storeId, String requestNo, String rejectReason);

    /** 询价邀请 → 通知供应商 */
    void notifyInquiryInvite(Long supplierId, String inquiryNo);

    /** 供应商已报价 → 通知管理员 */
    void notifyQuoteSubmit(String supplierName, String inquiryNo);

    /** 中标结果 → 通知供应商 */
    void notifyBidWon(Long supplierId, String inquiryNo);

    /** 未中标通知 → 通知供应商 */
    void notifyBidLost(Long supplierId, String inquiryNo);

    /** 采购单下达 → 通知供应商 */
    void notifyPoCreated(Long supplierId, String orderNo);

    /** 供应商发货 → 通知门店 */
    void notifyShipped(Long storeId, String orderNo, String supplierName);

    /** 门店确认收货 → 通知供应商 */
    void notifyReceived(Long supplierId, String orderNo, String storeName);

    /** 履约异常 → 通知供应商 + 管理员 */
    void notifyAbnormal(Long supplierId, String orderNo);
    
    /** 管理员标记异常 → 通知门店 + 供应商 + 管理员 */
    void notifyAbnormalToStoreAndSupplier(Long storeId, Long supplierId, String orderNo);

    /** 供应商响应异常 → 通知门店 + 管理员 */
    void notifyAbnormalResponded(Long storeId, String orderNo);

    /** 异常超时自动升级 → 通知管理员 */
    void notifyAbnormalEscalated(String orderNo, int escalationCount);

    /** 采购单终止 → 通知门店重新发起要货申请 */
    void notifyStoreReorderRequest(Long storeId, String orderNo, String reason);

    /** 门店发起出库申请 → 通知管理员审核 */
    void notifyOutboundSubmitted(Long storeId, String storeName, String outboundNo, int itemCount);

    /** 出库审核通过 → 通知门店 */
    void notifyOutboundApproved(Long storeId, String outboundNo);

    /** 出库审核驳回 → 通知门店 */
    void notifyOutboundRejected(Long storeId, String outboundNo, String reason);

    /** 出库申请作废 → 通知门店 */
    void notifyOutboundCancelled(Long storeId, String outboundNo);

    /** 门店发起盘点单 → 通知管理员审核 */
    void notifyStocktakeSubmitted(Long storeId, String storeName, String stocktakeNo, int itemCount);

    /** 盘点审核通过、差异已调账 → 通知门店 */
    void notifyStocktakeApproved(Long storeId, String stocktakeNo);

    /** 盘点审核驳回 → 通知门店 */
    void notifyStocktakeRejected(Long storeId, String stocktakeNo, String reason);

    /** 盘点单作废 → 通知门店 */
    void notifyStocktakeCancelled(Long storeId, String stocktakeNo);

    /** 门店发起调拨单 → 通知管理员审核 */
    void notifyTransferSubmitted(Long storeId, String storeName, String transferNo, int itemCount);

    /** 调拨审核通过、商品在途中 → 通知调入门店确认收货 */
    void notifyTransferApproved(Long toStoreId, String fromStoreName, String transferNo);

    /** 调拨审核驳回 → 通知调出门店 */
    void notifyTransferRejected(Long storeId, String transferNo, String reason);

    /** 调拨单作废 → 通知调出门店 */
    void notifyTransferCancelled(Long storeId, String transferNo);

    // 管理后台便捷方法

    /**
     * 发送通知（管理后台简化接口）
     * @param vo 通知参数
     */
    void sendNotice(AdminSendNoticeVO vo);

    /**
     * 填充接收人信息：根据 receiverId 反查账号和门店/供应商名称
     * @param notifications 通知列表
     */
    void enrichWithReceiverInfo(List<SysNotification> notifications);

}
