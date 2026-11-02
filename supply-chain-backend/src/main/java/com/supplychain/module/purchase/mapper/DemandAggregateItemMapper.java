package com.supplychain.module.purchase.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.module.purchase.dto.AggregateProductDTO;
import com.supplychain.module.purchase.entity.DemandAggregateItem;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 需求汇总明细 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-06-09
 */
@Mapper
public interface DemandAggregateItemMapper extends BaseMapper<DemandAggregateItem> {

    /**
     * 按商品维度统计待询价数据（联表查询 + MyBatis-Plus 分页）
     * 
     * @param page 分页对象
     * @param inquiryStatus 询价状态（0-待询价）
     * @param productName 商品名称（模糊搜索）
     * @return Page<AggregateProductDTO> 商品统计列表
     */
    Page<AggregateProductDTO> selectProductStatistics(Page<AggregateProductDTO> page,
                                                       @Param("inquiryStatus") String inquiryStatus,
                                                       @Param("productName") String productName);
}
