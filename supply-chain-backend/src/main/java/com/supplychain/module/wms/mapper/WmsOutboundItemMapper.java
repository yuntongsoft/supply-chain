package com.supplychain.module.wms.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.wms.entity.WmsOutboundItem;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;

/**
 * 出库明细 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-11-19
 */
@Mapper
public interface WmsOutboundItemMapper extends BaseMapper<WmsOutboundItem> {

    /**
     * 采购单明细上已被退供占用的数量（已出库 + 在途待审核），排除 excludeOrderId 这张单自身
     * 新建时传 0 表示不排除任何单，审核时传本单 ID 避免把自己的申请算进占用
     */
    @Select("SELECT IFNULL(SUM(i.outbound_qty), 0) FROM wms_outbound_item i "
            + "JOIN wms_outbound_order o ON o.id = i.outbound_id AND o.deleted = 0 "
            + "WHERE i.deleted = 0 AND i.order_item_id = #{orderItemId} "
            + "AND o.status IN ('0', '1') AND o.id <> #{excludeOrderId}")
    BigDecimal sumOccupiedQtyByOrderItem(@Param("orderItemId") Long orderItemId,
                                         @Param("excludeOrderId") Long excludeOrderId);
}
