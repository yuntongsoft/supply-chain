package com.supplychain.module.purchase.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.module.purchase.dto.AggregateProductDTO;
import com.supplychain.module.purchase.dto.ManualPurchaseCandidateDTO;
import com.supplychain.module.purchase.dto.ManualPurchaseRequestDTO;
import com.supplychain.module.purchase.entity.DemandAggregateItem;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;
import java.util.List;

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

    /**
     * 可直接采购的要货单：审核通过后仍有「未询价且没被买满」的需求行
     *
     * @return 要货单下拉项，按制单时间倒序，最多 100 张
     */
    List<ManualPurchaseRequestDTO> selectManualRequests();

    /**
     * 直接采购候选行：指定要货单里该供应商可供、仍有剩余的需求
     *
     * @param requestIds 要货单ID列表；编辑回显时传 null，此时只返回该单已占的行
     * @param supplierId 供应商ID
     * @param orderId    编辑中的采购单ID，新建传 null；非空时把该单已占的量算回余量，
     *                   并允许它已买满（inquiry_status 为 2）的行继续出现
     * @return 候选明细列表
     */
    List<ManualPurchaseCandidateDTO> selectManualCandidates(@Param("requestIds") List<Long> requestIds,
                                                            @Param("supplierId") Long supplierId,
                                                            @Param("orderId") Long orderId);

    /**
     * 占用需求：直接采购建单时把数量记到已购量上，占不动就整行失败
     * <p>
     * MySQL 按 SET 从左到右求值，inquiry_status 这行读到的是占用前的旧值，
     * 所以判断是否买满必须自己带上 + delta；已询价（'1'）的行不参与直采
     * </p>
     *
     * @param id    需求汇总明细ID
     * @param delta 本次占用数量
     * @return 影响行数，0 表示剩余需求不足
     */
    @Update("UPDATE demand_aggregate_item SET inquiry_status = "
            + "IF(purchased_quantity + #{delta} >= total_quantity, '2', inquiry_status), "
            + "purchased_quantity = purchased_quantity + #{delta}, update_time = NOW() "
            + "WHERE id = #{id} AND deleted = 0 AND inquiry_status <> '1' "
            + "AND purchased_quantity + #{delta} <= total_quantity")
    int occupy(@Param("id") Long id, @Param("delta") BigDecimal delta);

    /**
     * 释放占用：驳回或作废时退回数量，已购量减到 0 为止，不出现负数
     * <p>
     * 只有直接采购会写 purchased_quantity，所以释放时把因本列置为「已采购」的行退回「待询价」
     * </p>
     *
     * @param id  需求汇总明细ID
     * @param qty 退回数量
     * @return 影响行数
     */
    @Update("UPDATE demand_aggregate_item SET inquiry_status = "
            + "IF(inquiry_status = '2' AND purchased_quantity - #{qty} < total_quantity, '0', inquiry_status), "
            + "purchased_quantity = GREATEST(0, purchased_quantity - #{qty}), update_time = NOW() "
            + "WHERE id = #{id} AND deleted = 0")
    int release(@Param("id") Long id, @Param("qty") BigDecimal qty);
}
