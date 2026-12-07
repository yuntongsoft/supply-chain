package com.supplychain.module.purchase.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.purchase.dto.PurchaseOrderAbnormalDTO;
import com.supplychain.module.purchase.dto.PurchaseOrderAbnormalStatisticsDTO;
import com.supplychain.module.purchase.dto.SupplierAbnormalDraftDTO;
import com.supplychain.module.purchase.vo.AdminAbnormalHandleVO;
import com.supplychain.module.purchase.vo.StoreAbnormalSubmitVO;
import com.supplychain.module.purchase.vo.SupplierAbnormalResponseVO;

/**
 * 采购单异常 Service
 *
 * @author supply-chain
 * @since 2026-06-12
 */
public interface PurchaseOrderAbnormalService {

    /**
     * 门店提交异常工单
     *
     * @param orderId 采购单ID
     * @param vo      异常提交信息
     */
    void submitAbnormal(Long orderId, StoreAbnormalSubmitVO vo);
    
    /**
     * 管理员标记异常（通知门店+供应商）
     *
     * @param orderId 采购单ID
     * @param vo      异常标记信息
     */
    void adminMarkAbnormal(Long orderId, StoreAbnormalSubmitVO vo);

    /**
     * 供应商响应异常
     *
     * @param abnormalId 异常ID
     * @param vo         供应商回复
     */
    void supplierRespond(Long abnormalId, SupplierAbnormalResponseVO vo);

    /**
     * 供应商起草异常回复（只起草，不提交、不写业务表）
     *
     * @param abnormalId 异常ID
     * @return 回复草稿
     */
    SupplierAbnormalDraftDTO supplierAiDraft(Long abnormalId);

    /**
     * 管理员处理异常
     *
     * @param abnormalId 异常ID
     * @param vo         处理信息
     */
    void adminHandleAbnormal(Long abnormalId, AdminAbnormalHandleVO vo);

    /**
     * 管理员关闭异常工单（不再跟进）
     *
     * @param abnormalId 异常ID
     * @param reason     关闭原因
     */
    void closeAbnormal(Long abnormalId, String reason);

    /**
     * 分页查询异常列表
     *
     * @param param        分页参数
     * @param abnormalStatus 异常状态（可选）
     * @param keyword      关键词搜索（可选）
     * @return 异常分页结果
     */
    PageResult<PurchaseOrderAbnormalDTO> page(PageParam param, Integer abnormalStatus, String keyword);

    /**
     * 分页查询异常列表（按供应商过滤）
     *
     * @param param        分页参数
     * @param abnormalStatus 异常状态（可选）
     * @param keyword      关键词搜索（可选）
     * @return 异常分页结果
     */
    PageResult<PurchaseOrderAbnormalDTO> pageBySupplier(PageParam param, Integer abnormalStatus, String keyword);

    /**
     * 分页查询异常列表（按门店过滤）
     *
     * @param param        分页参数
     * @param abnormalStatus 异常状态（可选）
     * @return 异常分页结果
     */
    PageResult<PurchaseOrderAbnormalDTO> pageByStore(PageParam param, Integer abnormalStatus);

    /**
     * 查询异常详情
     *
     * @param id 异常ID
     * @return 异常详情
     */
    PurchaseOrderAbnormalDTO getById(Long id);

    /**
     * 查询采购单的异常记录
     *
     * @param orderId 采购单ID
     * @return 异常记录列表
     */
    java.util.List<PurchaseOrderAbnormalDTO> getByOrderId(Long orderId);

    /**
     * 门店查看异常详情（校验归属）
     *
     * @param id 异常ID
     * @return 异常详情
     */
    PurchaseOrderAbnormalDTO getStoreDetail(Long id);

    /**
     * 门店按采购单查询异常（校验归属并按门店过滤）
     *
     * @param orderId 采购单ID
     * @return 异常记录列表
     */
    java.util.List<PurchaseOrderAbnormalDTO> getStoreByOrderId(Long orderId);

    /**
     * 供应商查看异常详情（校验归属）
     *
     * @param id 异常ID
     * @return 异常详情
     */
    PurchaseOrderAbnormalDTO getSupplierDetail(Long id);

    /**
     * 供应商按采购单查询异常（校验归属）
     *
     * @param orderId 采购单ID
     * @return 异常记录列表
     */
    java.util.List<PurchaseOrderAbnormalDTO> getSupplierByOrderId(Long orderId);

    /**
     * 当前登录账号是否可查看该异常证据文件
     * 管理员不受限；门店仅限本店相关异常，供应商仅限本单异常
     *
     * @param fileId 文件 ID
     * @return true-可访问 false-无权访问
     */
    boolean canAccessEvidence(Long fileId);

    /**
     * 定时任务：检测逾期未配货/发货的订单
     */
    void checkOverdueOrders();

    /**
     * 定时任务：异常升级检测
     */
    void escalateAbnormals();

    /**
     * 获取供应商异常统计数据（按状态分组）
     *
     * @return 包含 pending、processing、resolved 数量的对象
     */
    Object getSupplierStats();

    /**
     * 获取门店异常统计数据（按状态分组）
     *
     * @return 包含 pending、processing、resolved 数量的对象
     */
    Object getStoreStats();

    /**
     * 获取异常统计数据（管理员端，全量统计）
     *
     * @return 异常统计数据
     */
    PurchaseOrderAbnormalStatisticsDTO getAdminStats();
}
