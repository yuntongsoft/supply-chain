package com.supplychain.module.dashboard.mapper;

import com.supplychain.module.dashboard.dto.DashboardPendingRowDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 首页看板 Mapper 接口
 * 跨表 UNION 与聚合统计集中在 XML 中实现
 *
 * @author supply-chain
 * @since 2026-06-19
 */
@Mapper
public interface DashboardMapper {

    /**
     * 统计待审核要货单数量。要货模块没有自己的统计服务，口径由本方法与要货审核页共用
     */
    Long countPendingRequests(@Param("status") String status);

    /**
     * 一次取回仓储与补货各单据的待办数量，返回 [{docType, cnt}, ...]
     */
    List<Map<String, Object>> countWarehouseBacklog();

    /**
     * 在库金额，逐行「数量 × 移动加权成本」取整后求和，与成本报表的库存金额同口径
     */
    BigDecimal sumInventoryAmount();

    /**
     * 各类待办单据，每类取最早的若干条，返回同一列形的行集
     */
    List<DashboardPendingRowDTO> listPendingRows(@Param("limit") int limit);

    /**
     * 区间内采购趋势：byMonth 按月聚合，withYear 在按日聚合时给桶键带上一年
     */
    List<Map<String, Object>> getTrendData(@Param("start") LocalDateTime start,
                                           @Param("end") LocalDateTime end,
                                           @Param("byMonth") boolean byMonth,
                                           @Param("withYear") boolean withYear);
}
