package com.supplychain.module.wms.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.wms.entity.WmsInboundItem;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;

/**
 * 入库明细 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-11-18
 */
@Mapper
public interface WmsInboundItemMapper extends BaseMapper<WmsInboundItem> {

    /**
     * 采购单明细的合格入库数量累计，作为退供数量上限
     */
    @Select("SELECT IFNULL(SUM(i.qualified_qty), 0) FROM wms_inbound_item i "
            + "JOIN wms_inbound_order o ON o.id = i.inbound_id AND o.deleted = 0 "
            + "WHERE i.deleted = 0 AND i.order_item_id = #{orderItemId} AND o.status = '2'")
    BigDecimal sumQualifiedQtyByOrderItem(@Param("orderItemId") Long orderItemId);

    /**
     * 取该仓库该商品最近一次有单价的合格入库单价，作为出库成本快照
     */
    @Select("SELECT i.unit_price FROM wms_inbound_item i "
            + "JOIN wms_inbound_order o ON o.id = i.inbound_id AND o.deleted = 0 "
            + "WHERE i.deleted = 0 AND i.product_id = #{productId} AND o.warehouse_id = #{warehouseId} "
            + "AND o.status = '2' AND i.unit_price IS NOT NULL AND i.qualified_qty > 0 "
            + "ORDER BY o.inbound_time DESC, i.id DESC LIMIT 1")
    BigDecimal selectLatestUnitPrice(@Param("warehouseId") Long warehouseId, @Param("productId") Long productId);
}
