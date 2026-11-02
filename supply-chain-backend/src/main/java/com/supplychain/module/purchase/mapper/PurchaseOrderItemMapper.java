package com.supplychain.module.purchase.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.inquiry.dto.ProductPriceHistoryDTO;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.store.dto.StorePurchaseOrderDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 采购单明细 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-06-05
 */
@Mapper
public interface PurchaseOrderItemMapper extends BaseMapper<PurchaseOrderItem> {

    /**
     * 查询门店收货记录列表（分页）
     * 
     * @param storeId 门店ID
     * @param offset 偏移量
     * @param pageSize 每页数量
     * @return 门店收货记录列表
     */
    List<StorePurchaseOrderDTO> selectStoreReceiveList(
        @Param("storeId") Long storeId,
        @Param("offset") int offset,
        @Param("pageSize") int pageSize
    );

    /**
     * 查询门店收货记录总数
     * 
     * @param storeId 门店ID
     * @return 总数
     */
    long selectStoreReceiveListCount(@Param("storeId") Long storeId);

    /**
     * 查询商品历史成交记录（分页）
     */
    List<ProductPriceHistoryDTO.PriceRecord> selectPriceHistoryByProduct(
            @Param("productId") Long productId,
            @Param("limit") int limit,
            @Param("offset") int offset);

    /**
     * 批量聚合多个商品的历史成交统计
     */
    List<Map<String, Object>> selectPriceStatsByProducts(
            @Param("productIds") List<Long> productIds,
            @Param("recentFrom") LocalDateTime recentFrom);

    /**
     * 批量取各商品最新一笔成交（每商品可能返回多条，由调用方取第一条）
     */
    List<Map<String, Object>> selectLatestPriceByProducts(@Param("productIds") List<Long> productIds);
}
