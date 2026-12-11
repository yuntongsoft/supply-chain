package com.supplychain.module.purchase.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.purchase.dto.ManualPurchaseCandidateDTO;
import com.supplychain.module.purchase.dto.ManualPurchaseRequestDTO;
import com.supplychain.module.purchase.dto.PurchaseOrderAdminDTO;
import com.supplychain.module.purchase.dto.PurchaseOrderFulfillmentDTO;
import com.supplychain.module.purchase.dto.PurchaseOrderStatisticsDTO;
import com.supplychain.module.purchase.vo.DirectPurchaseOrderCreateVO;
import com.supplychain.module.purchase.vo.ManualPurchaseOrderVO;
import com.supplychain.module.purchase.vo.PurchaseOrderAuditVO;
import com.supplychain.module.purchase.vo.PurchaseOrderCreateVO;
import com.supplychain.module.purchase.vo.PurchaseOrderPreEditVO;

import java.util.List;

/**
 * 采购单 Service 接口
 *
 * @author supply-chain
 * @since 2026-06-19
 */
public interface PurchaseOrderService {

    /**
     * 分页查询采购单
     */
    PageResult<PurchaseOrderAdminDTO> page(PageParam param, String status, String statuses, String keyword, String createTimeStart, String createTimeEnd, Long supplierId);

    /**
     * 根据ID获取采购单详情
     */
    PurchaseOrderAdminDTO getById(Long id);

    /**
     * 根据询价单中标状态自动生成采购单；携带采购价时先同步到报价明细，与建单同一事务
     */
    void autoCreateFromWonQuotes(PurchaseOrderCreateVO vo);

    /**
     * 获取履约进度
     */
    List<PurchaseOrderFulfillmentDTO> getFulfillmentProgress(Long id);

    /**
     * 获取履约看板数据（待配送、待配货、配货完成、已发货、门店待收货状态的订单）
     */
    List<PurchaseOrderAdminDTO> getFulfillmentDashboard();

    /**
     * 获取采购单统计数据
     */
    PurchaseOrderStatisticsDTO getStatistics();

    /**
     * 预编辑更新采购单（修改预计到货日、备注、单价）
     */
    void preEditUpdate(PurchaseOrderPreEditVO vo);

    /**
     * 直接询价模式生成采购单（中标后手动填写门店要货数量）
     */
    void createFromDirectInquiry(DirectPurchaseOrderCreateVO vo);

    /**
     * 可直接采购的要货单：整单需求都已买满或已进询价流程的不在列表里
     */
    List<ManualPurchaseRequestDTO> manualRequests();

    /**
     * 直接采购候选行：已审核要货单里该供应商可供、仍有剩余的需求；带 orderId 时把该单已占的量算回余量
     */
    List<ManualPurchaseCandidateDTO> manualCandidates(List<Long> requestIds, Long supplierId, Long orderId);

    /**
     * 待审核直接采购单的编辑回显
     */
    List<ManualPurchaseCandidateDTO> manualOrderRows(Long id);

    /**
     * 总部直接采购建单：占住需求数量后落在待审核，审核通过才进入履约
     */
    Long manualCreate(ManualPurchaseOrderVO vo);

    /**
     * 编辑待审核的直接采购单：退回旧占用再按新行占用，明细整单替换
     */
    void manualUpdate(Long id, ManualPurchaseOrderVO vo);

    /**
     * 审核直接采购单：通过补履约记录并通知供应商，驳回退回占用的需求
     */
    void manualAudit(Long id, PurchaseOrderAuditVO vo);

    /**
     * 作废尚未发货的直接采购单，同时退回它占用的需求数量
     */
    void manualVoid(Long id);
}
