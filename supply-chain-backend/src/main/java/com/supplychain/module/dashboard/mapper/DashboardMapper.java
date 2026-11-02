package com.supplychain.module.dashboard.mapper;

import com.supplychain.module.inquiry.entity.InquiryOrder;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseRequest;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/**
 * 首页看板 Mapper 接口
 * 复杂统计查询集中在 XML 中实现
 *
 * @author supply-chain
 * @since 2026-06-19
 */
@Mapper
public interface DashboardMapper {

    /**
     * 统计待审核要货单数量
     */
    Long countPendingRequests(@Param("status") String status);

    /**
     * 统计询价中单据数量
     */
    Long countInquiringOrders(@Param("statuses") List<String> statuses);

    /**
     * 统计待履约采购单数量
     */
    Long countOrdersByStatuses(@Param("statuses") List<String> statuses);

    /**
     * 查询待审核要货单列表
     */
    List<PurchaseRequest> listPendingRequests(@Param("status") String status, @Param("limit") int limit);

    /**
     * 查询报价中询价单列表
     */
    List<InquiryOrder> listInquiringOrders(@Param("statuses") List<String> statuses, @Param("limit") int limit);

    /**
     * 查询待履约采购单列表
     */
    List<PurchaseOrder> listPendingFulfillmentOrders(@Param("statuses") List<String> statuses, @Param("limit") int limit);

    /**
     * 批量查询近7天采购统计数据
     * 返回格式: [{date: "06-01", quantity: 10, amount: 5000}, ...]
     */
    List<Map<String, Object>> getTrendDataLast7Days();

    /**
     * 批量查询商品分类统计
     * 返回格式: [{categoryId: 1, categoryName: "生鲜", productCount: 100}, ...]
     */
    List<Map<String, Object>> getCategoryStatistics();
}
