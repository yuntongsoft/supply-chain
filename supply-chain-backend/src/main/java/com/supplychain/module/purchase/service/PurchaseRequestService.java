package com.supplychain.module.purchase.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.purchase.dto.AggregateProductDTO;
import com.supplychain.module.purchase.entity.DemandAggregateItem;
import com.supplychain.module.purchase.entity.PurchaseRequest;
import com.supplychain.module.purchase.entity.PurchaseRequestReviewLog;
import com.supplychain.module.purchase.vo.ImportAggregateResultVO;
import com.supplychain.module.purchase.vo.PurchaseRequestQueryVO;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * 要货单 Service 接口
 *
 * @author supply-chain
 * @since 2026-06-17
 */
public interface PurchaseRequestService {

    /**
     * 分页查询要货单
     */
    PageResult<PurchaseRequest> page(PageParam param, PurchaseRequestQueryVO queryVO);

    /**
     * 根据ID获取要货单详情
     */
    PurchaseRequest getById(Long id);

    /**
     * 审核要货单
     */
    void review(Long id, String result, String rejectReason);

    /**
     * 批量审核要货单
     */
    void batchReview(List<Long> ids, String result, String rejectReason);

    /**
     * 智能需求汇总
     */
    List<DemandAggregateItem> getAggregate();


    /**
     * 查询需求汇总商品列表（按商品维度汇总所有要货单）
     */
    PageResult<AggregateProductDTO> getAggregateProductList(PageParam param, String productName, String inquiryStatus);


    /**
     * 查询审核日志
     */
    List<PurchaseRequestReviewLog> getReviewLogs(Long requestId);

    /**
     * 从 Excel 导入要货明细并生成需求汇总
     */
    ImportAggregateResultVO importDemandAggregate(MultipartFile file);
}
