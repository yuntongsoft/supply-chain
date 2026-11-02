package com.supplychain.module.purchase.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.purchase.dto.PurchaseOrderAdminDTO;
import com.supplychain.module.purchase.dto.PurchaseOrderFulfillmentDTO;
import com.supplychain.module.purchase.dto.PurchaseOrderStatisticsDTO;
import com.supplychain.module.purchase.entity.PurchaseOrderFulfillment;
import com.supplychain.module.purchase.vo.DirectPurchaseOrderCreateVO;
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
    PageResult<PurchaseOrderAdminDTO> page(PageParam param, String status, String statuses, String keyword, Boolean includeCompleted, String createTimeStart, String createTimeEnd);

    /**
     * 根据ID获取采购单详情
     */
    PurchaseOrderAdminDTO getById(Long id);

    /**
     * 择优下单（根据报价选标生成采购单）- 旧版，支持单个供应商
     */
    void createFromQuotes(List<Long> quoteItemIds);

    /**
     * 自动择优下单（只传询价单ID，根据中标状态自动生成采购单）
     * 
     * 业务逻辑：
     * 1. 查询该询价单的所有报价及明细
     * 2. 筛选出中标的报价明细（quote_item.status = 1）
     * 3. 按供应商分组，为每个供应商创建采购单
     * 4. 创建采购单明细、履约记录
     * 5. 更新询价单和报价单状态
     */
    void autoCreateFromWonQuotes(Long inquiryId);

    /**
     * 标记异常
     */
    void markAbnormal(Long id, String type, String description, String action);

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
}
