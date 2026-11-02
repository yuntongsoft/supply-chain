package com.supplychain.module.purchase.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.purchase.entity.PurchaseRequest;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 要货单 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-06-04
 */
@Mapper
public interface PurchaseRequestMapper extends BaseMapper<PurchaseRequest> {

    /**
     * 批量统计多个门店在指定时间范围内的要货数量
     *
     * @param storeIds 门店ID列表
     * @param startTime 开始时间
     * @param endTime 结束时间
     * @return 门店ID和对应的要货数量映射列表
     */
    List<Map<String, Object>> countByStoreIds(
            @Param("storeIds") List<Long> storeIds,
            @Param("startTime") LocalDateTime startTime,
            @Param("endTime") LocalDateTime endTime);
}
