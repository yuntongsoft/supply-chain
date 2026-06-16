package com.supplychain.module.purchase.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.store.dto.StorePurchaseOrderDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 采购单明细 Mapper 接口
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
}
